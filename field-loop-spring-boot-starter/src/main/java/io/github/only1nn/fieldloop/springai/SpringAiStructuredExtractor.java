package io.github.only1nn.fieldloop.springai;

import io.github.only1nn.fieldloop.core.model.ExtractedField;
import io.github.only1nn.fieldloop.core.model.ExtractionOutput;
import io.github.only1nn.fieldloop.core.model.ExtractionRequest;
import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.model.FieldDefinition;
import io.github.only1nn.fieldloop.core.model.Issue;
import io.github.only1nn.fieldloop.core.model.RepairRequest;
import io.github.only1nn.fieldloop.core.model.Usage;
import io.github.only1nn.fieldloop.core.spi.StructuredExtractor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.template.NoOpTemplateRenderer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * 描述：基于 Spring AI ChatClient 的抽取适配器：负责构造提示词、调用模型、解析 JSON 信封并透传用量/模型信息。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class SpringAiStructuredExtractor implements StructuredExtractor {

    public static final String EXTRACTOR_NAME = "spring-ai";
    private static final String NO_MODEL = "unknown";

    private final ChatClient chatClient;
    private final JsonMapper mapper = JsonMapper.builder().build();

    public SpringAiStructuredExtractor(ChatClient chatClient) {
        this.chatClient = Objects.requireNonNull(chatClient, "chatClient");
    }

    /**
     * 描述：首轮全量抽取：提示词携带系统规则、Schema 字段定义与原文，解析 {@code {"fields":...}} 信封。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    @Override
    public ExtractionOutput extract(ExtractionRequest request) {
        Objects.requireNonNull(request, "request");
        String system = baseSystemPrompt(request.schema());
        StringBuilder user = new StringBuilder();
        user.append("请从以下文档原文中抽取 Schema 中定义的全部字段。\n\n");
        appendDocument(user, request.document().documentId(), request.document().text());
        return call(request.schema(), system, user.toString(), null);
    }

    /**
     * 描述：定向修复：提示词明确只允许返回 targetPaths，并附当前失败值、阻塞 issue 与原文；结果按目标字段过滤。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    @Override
    public ExtractionOutput repair(RepairRequest request) {
        Objects.requireNonNull(request, "request");
        String system = baseSystemPrompt(request.schema()) + """

                这是定向修复轮次（第 %d 轮）。你只能修复下面列出的目标字段：
                %s
                硬性要求：
                - 只返回 fields 中的目标字段，禁止返回任何非目标字段，禁止改动非目标字段。
                - 只根据原文纠错或补抽，不得编造；原文确实没有时 value 为 null。
                - 仍然只输出一个 JSON 对象：{"fields":{...}}。
                """.formatted(request.attempt(), String.join(", ", request.targetPaths()));
        StringBuilder user = new StringBuilder();
        user.append("请定向修复以下目标字段：")
                .append(String.join(", ", request.targetPaths()))
                .append("\n\n当前已抽取结果（JSON，仅供参考）：\n")
                .append(toJson(request.currentValues()))
                .append("\n\n确定性校验发现的不通过问题（JSON）：\n");
        List<Map<String, Object>> issueViews = new ArrayList<>();
        for (Issue issue : request.issues()) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("code", issue.code());
            view.put("ruleId", issue.ruleId());
            view.put("fieldPaths", issue.fieldPaths());
            view.put("message", issue.message());
            view.put("expected", issue.expected());
            view.put("actual", issue.actual());
            issueViews.add(view);
        }
        user.append(toJson(issueViews)).append("\n\n");
        appendDocument(user, request.document().documentId(), request.document().text());
        Set<String> targets = Set.copyOf(request.targetPaths());
        return call(request.schema(), system, user.toString(), targets);
    }

    private ExtractionOutput call(ExtractionSchema schema, String system, String user, Set<String> targetPaths) {
        long startedNanos = System.nanoTime();
        ChatResponse response = chatClient.prompt()
                .system(system)
                .user(user)
                .templateRenderer(new NoOpTemplateRenderer())
                .call()
                .chatResponse();
        long latencyMs = Math.max(0L, (System.nanoTime() - startedNanos) / 1_000_000L);
        if (response == null) {
            throw new IllegalStateException("模型响应为空");
        }
        String content = response.getResult() == null || response.getResult().getOutput() == null
                ? null
                : response.getResult().getOutput().getText();
        if (content == null || content.isBlank()) {
            throw new IllegalStateException("模型返回为空");
        }
        List<ExtractedField> fields = parseFields(content);
        if (targetPaths != null) {
            fields = fields.stream().filter(field -> targetPaths.contains(field.path())).toList();
        }
        ChatResponseMetadata metadata = response.getMetadata();
        String model = metadata == null || metadata.getModel() == null || metadata.getModel().isBlank()
                ? NO_MODEL
                : metadata.getModel();
        Usage usage = toUsage(metadata == null ? null : metadata.getUsage());
        return new ExtractionOutput(schema.schemaId(), schema.schemaVersion(), fields, usage, latencyMs,
                EXTRACTOR_NAME, model);
    }

    private String baseSystemPrompt(ExtractionSchema schema) {
        return """
                你是文档结构化抽取组件 field-loop 的抽取器。你只做一件事：从给定原文中抽取指定字段，并返回严格的 JSON。

                硬性要求：
                1. 只输出一个 JSON 对象，不要 Markdown 代码块、不要解释、不要任何前后缀。
                2. 顶层形状固定为：{"fields":{"<字段路径>":{"value":<值>,"provenance":"<原文摘录>","confidence":<0到1的数字>}}}
                3. 只抽取下方字段定义中列出的顶层字段，不得添加其他字段名。
                4. value 必须来自原文，不得编造、猜测或做业务推断；原文没有的字段：value 为 null，provenance 为空字符串。
                5. provenance 必须是原文中一字不差的连续片段，不得改写、总结或拼接。
                6. 日期输出 ISO 格式 yyyy-MM-dd；金额输出十进制字符串（例如 "1234.50"），不带货币符号、千分位或单位。
                7. 数组字段的 value 是对象数组，每个元素的键为 itemFields 中定义的字段路径。
                8. confidence 为 0 到 1 之间的数字。

                字段定义（JSON）：
                """ + toJson(schemaDefinition(schema));
    }

    private Map<String, Object> schemaDefinition(ExtractionSchema schema) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("schemaId", schema.schemaId());
        root.put("schemaVersion", schema.schemaVersion());
        List<Map<String, Object>> fieldList = new ArrayList<>();
        for (FieldDefinition field : schema.fields()) {
            fieldList.add(fieldDefinition(field));
        }
        root.put("fields", fieldList);
        return root;
    }

    private Map<String, Object> fieldDefinition(FieldDefinition field) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("path", field.path());
        map.put("type", field.type().name());
        map.put("required", field.required());
        if (!field.description().isBlank()) {
            map.put("description", field.description());
        }
        if (!field.allowedValues().isEmpty()) {
            map.put("allowedValues", field.allowedValues());
        }
        if (field.maxScale() != null) {
            map.put("maxScale", field.maxScale());
        }
        if (field.minValue() != null) {
            map.put("minValue", field.minValue());
        }
        if (field.maxValue() != null) {
            map.put("maxValue", field.maxValue());
        }
        if (field.minLength() != null) {
            map.put("minLength", field.minLength());
        }
        if (field.maxLength() != null) {
            map.put("maxLength", field.maxLength());
        }
        if (!field.itemFields().isEmpty()) {
            List<Map<String, Object>> items = new ArrayList<>();
            for (FieldDefinition item : field.itemFields()) {
                items.add(fieldDefinition(item));
            }
            map.put("itemFields", items);
        }
        return map;
    }

    private void appendDocument(StringBuilder builder, String documentId, String text) {
        builder.append("<<<DOCUMENT id=\"").append(documentId == null ? "" : documentId).append("\">>>\n")
                .append(text)
                .append("\n<<<END DOCUMENT>>>");
    }

    private List<ExtractedField> parseFields(String content) {
        int first = content.indexOf('{');
        int last = content.lastIndexOf('}');
        if (first < 0 || last <= first) {
            throw new IllegalStateException("模型输出不是合法 JSON 对象");
        }
        JsonNode root;
        try {
            root = mapper.readTree(content.substring(first, last + 1));
        } catch (RuntimeException ex) {
            throw new IllegalStateException("模型输出不是合法 JSON 对象", ex);
        }
        JsonNode fieldsNode = root == null ? null : root.get("fields");
        if (fieldsNode == null || !fieldsNode.isObject()) {
            throw new IllegalStateException("模型输出缺少 fields 对象");
        }
        List<ExtractedField> fields = new ArrayList<>();
        for (Map.Entry<String, JsonNode> property : fieldsNode.properties()) {
            String path = property.getKey();
            JsonNode entry = property.getValue();
            JsonNode valueNode;
            String provenance = "";
            Double confidence = null;
            if (entry != null && entry.isObject() && entry.has("value")) {
                valueNode = entry.get("value");
                JsonNode provenanceNode = entry.get("provenance");
                if (provenanceNode != null && !provenanceNode.isNull()) {
                    provenance = provenanceNode.isString() ? provenanceNode.stringValue() : provenanceNode.asText();
                }
                JsonNode confidenceNode = entry.get("confidence");
                if (confidenceNode != null && confidenceNode.isNumber()) {
                    confidence = confidenceNode.doubleValue();
                }
            } else {
                valueNode = entry;
            }
            fields.add(new ExtractedField(path, natural(valueNode), null, provenance, confidence));
        }
        return fields;
    }

    private Object natural(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isString()) {
            return node.stringValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if (node.isIntegralNumber()) {
            return node.longValue();
        }
        if (node.isNumber()) {
            BigDecimal decimal = node.decimalValue();
            return decimal;
        }
        if (node.isArray()) {
            List<Object> list = new ArrayList<>();
            for (JsonNode item : node) {
                list.add(natural(item));
            }
            return list;
        }
        if (node.isObject()) {
            Map<String, Object> map = new LinkedHashMap<>();
            for (Map.Entry<String, JsonNode> property : node.properties()) {
                map.put(property.getKey(), natural(property.getValue()));
            }
            return map;
        }
        return node.asText();
    }

    private Usage toUsage(org.springframework.ai.chat.metadata.Usage usage) {
        if (usage == null) {
            return Usage.ZERO;
        }
        int prompt = positive(usage.getPromptTokens());
        int completion = positive(usage.getCompletionTokens());
        int total = usage.getTotalTokens() == null ? prompt + completion : positive(usage.getTotalTokens());
        return new Usage(prompt, completion, total);
    }

    private int positive(Integer value) {
        return value == null ? 0 : Math.max(0, value);
    }

    private String toJson(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (RuntimeException ex) {
            Map<String, Object> fallback = new TreeMap<>();
            fallback.put("unserializable", String.valueOf(value));
            return fallback.toString();
        }
    }
}
