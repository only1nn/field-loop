package io.github.only1nn.fieldloop.eval;

import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.model.FieldDefinition;
import io.github.only1nn.fieldloop.eval.model.DatasetDocument;
import io.github.only1nn.fieldloop.eval.model.DatasetManifest;
import io.github.only1nn.fieldloop.eval.model.EvaluationDataset;
import io.github.only1nn.fieldloop.eval.model.ExpectedIssue;
import io.github.only1nn.fieldloop.eval.model.GoldRecord;
import io.github.only1nn.fieldloop.eval.model.ModelEnvelope;
import io.github.only1nn.fieldloop.eval.model.ModelField;
import io.github.only1nn.fieldloop.eval.model.ReplayScript;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Objects;

/**
 * 描述：从资源源加载 manifest.json、gold.jsonl、fixtures.json 与 documents/*.txt，并校验数据结构与 Schema 版本一致性。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class DatasetLoader {

    /**
     * 描述：加载并校验数据集；格式错误统一抛 IllegalArgumentException 并带具体位置说明。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public EvaluationDataset load(ResourceSource source, ExtractionSchema schema) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(schema, "schema");
        DatasetManifest manifest = loadManifest(source);
        if (!manifest.schemaId().equals(schema.schemaId()) || !manifest.schemaVersion().equals(schema.schemaVersion())) {
            throw new IllegalArgumentException("数据集 Schema 版本不匹配：manifest="
                    + manifest.schemaId() + "@" + manifest.schemaVersion()
                    + "，当前=" + schema.schemaId() + "@" + schema.schemaVersion());
        }
        Map<String, ReplayScript> scripts = loadScripts(source, schema);
        List<GoldRecord> goldRecords = loadGold(source, schema);
        if (goldRecords.isEmpty()) {
            throw new IllegalArgumentException("gold.jsonl 不能为空");
        }
        List<DatasetDocument> documents = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (GoldRecord gold : goldRecords) {
            if (!seen.add(gold.documentId())) {
                throw new IllegalArgumentException("gold.jsonl 存在重复 documentId：" + gold.documentId());
            }
            ReplayScript script = scripts.get(gold.documentId());
            if (script == null) {
                throw new IllegalArgumentException("fixtures.json 缺少文档的回放脚本：" + gold.documentId());
            }
            String text = readText(source, "documents/" + gold.documentId() + ".txt");
            documents.add(new DatasetDocument(gold.documentId(), gold.documentId() + ".txt", text, gold, script));
        }
        for (String scriptId : scripts.keySet()) {
            if (!seen.contains(scriptId)) {
                throw new IllegalArgumentException("fixtures.json 含 gold.jsonl 未定义的文档脚本：" + scriptId);
            }
        }
        return new EvaluationDataset(manifest, documents);
    }

    private DatasetManifest loadManifest(ResourceSource source) {
        JsonNode root = readJson(source, "manifest.json");
        if (!root.isObject()) {
            throw new IllegalArgumentException("manifest.json 顶层必须是对象");
        }
        return new DatasetManifest(
                requiredText(root, "datasetId", "manifest.json"),
                requiredText(root, "schemaId", "manifest.json"),
                requiredText(root, "schemaVersion", "manifest.json"),
                optionalText(root, "description", "manifest.json"));
    }

    private Map<String, ReplayScript> loadScripts(ResourceSource source, ExtractionSchema schema) {
        JsonNode root = readJson(source, "fixtures.json");
        if (!root.isObject()) {
            throw new IllegalArgumentException("fixtures.json 顶层必须是对象");
        }
        Map<String, ReplayScript> scripts = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : root.properties()) {
            String documentId = entry.getKey();
            JsonNode scriptNode = entry.getValue();
            String where = "fixtures.json[" + documentId + "]";
            if (!scriptNode.isObject()) {
                throw new IllegalArgumentException(where + " 必须是对象");
            }
            ModelEnvelope extract = parseEnvelope(scriptNode.get("extract"), schema, where + ".extract");
            JsonNode repairsNode = scriptNode.get("repairs");
            List<ModelEnvelope> repairs = new ArrayList<>();
            if (repairsNode != null && !repairsNode.isNull()) {
                if (!repairsNode.isArray()) {
                    throw new IllegalArgumentException(where + ".repairs 必须是数组");
                }
                int index = 0;
                for (JsonNode repairNode : repairsNode) {
                    repairs.add(parseEnvelope(repairNode, schema, where + ".repairs[" + index + "]"));
                    index++;
                }
            }
            scripts.put(documentId, new ReplayScript(extract, repairs));
        }
        return scripts;
    }

    private ModelEnvelope parseEnvelope(JsonNode envelopeNode, ExtractionSchema schema, String where) {
        if (envelopeNode == null || !envelopeNode.isObject()) {
            throw new IllegalArgumentException(where + " 必须是对象");
        }
        JsonNode fieldsNode = envelopeNode.get("fields");
        if (fieldsNode == null || !fieldsNode.isObject()) {
            throw new IllegalArgumentException(where + ".fields 必须是对象");
        }
        Map<String, ModelField> fields = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : fieldsNode.properties()) {
            String path = entry.getKey();
            JsonNode fieldNode = entry.getValue();
            String fieldWhere = where + ".fields." + path;
            if (!fieldNode.isObject()) {
                throw new IllegalArgumentException(fieldWhere + " 必须是对象");
            }
            JsonNode valueNode = fieldNode.get("value");
            FieldDefinition definition = schema.field(path);
            Object value = definition == null ? ValueCodec.natural(valueNode) : ValueCodec.decodeField(definition, valueNode);
            String provenance = "";
            JsonNode provenanceNode = fieldNode.get("provenance");
            if (provenanceNode != null && !provenanceNode.isNull()) {
                if (!provenanceNode.isString()) {
                    throw new IllegalArgumentException(fieldWhere + ".provenance 必须是字符串");
                }
                provenance = provenanceNode.stringValue();
            }
            Double confidence = null;
            JsonNode confidenceNode = fieldNode.get("confidence");
            if (confidenceNode != null && !confidenceNode.isNull()) {
                if (!confidenceNode.isNumber()) {
                    throw new IllegalArgumentException(fieldWhere + ".confidence 必须是数字");
                }
                confidence = confidenceNode.doubleValue();
            }
            fields.put(path, new ModelField(value, provenance, confidence));
        }
        return new ModelEnvelope(fields);
    }

    private List<GoldRecord> loadGold(ResourceSource source, ExtractionSchema schema) {
        String text = readText(source, "gold.jsonl");
        List<GoldRecord> records = new ArrayList<>();
        int lineNumber = 0;
        for (String line : text.lines().toList()) {
            lineNumber++;
            if (line.isBlank()) {
                continue;
            }
            JsonNode node;
            try {
                node = EvalJson.MAPPER.readTree(line);
            } catch (RuntimeException ex) {
                throw new IllegalArgumentException("gold.jsonl 第 " + lineNumber + " 行不是合法 JSON：" + ex.getMessage(), ex);
            }
            String where = "gold.jsonl 第 " + lineNumber + " 行";
            if (node == null || !node.isObject()) {
                throw new IllegalArgumentException(where + " 必须是对象");
            }
            String documentId = requiredText(node, "documentId", where);
            JsonNode fieldsNode = node.get("fields");
            if (fieldsNode == null || !fieldsNode.isObject()) {
                throw new IllegalArgumentException(where + ".fields 必须是对象");
            }
            List<ExpectedIssue> expectedIssues = new ArrayList<>();
            JsonNode issuesNode = node.get("expectedInitialBlockingIssues");
            if (issuesNode != null && !issuesNode.isNull()) {
                if (!issuesNode.isArray()) {
                    throw new IllegalArgumentException(where + ".expectedInitialBlockingIssues 必须是数组");
                }
                int index = 0;
                for (JsonNode issueNode : issuesNode) {
                    String issueWhere = where + ".expectedInitialBlockingIssues[" + index + "]";
                    if (!issueNode.isObject()) {
                        throw new IllegalArgumentException(issueWhere + " 必须是对象");
                    }
                    List<String> paths = new ArrayList<>();
                    JsonNode pathsNode = issueNode.get("fieldPaths");
                    if (pathsNode != null && !pathsNode.isNull()) {
                        if (!pathsNode.isArray()) {
                            throw new IllegalArgumentException(issueWhere + ".fieldPaths 必须是数组");
                        }
                        for (JsonNode pathNode : pathsNode) {
                            if (!pathNode.isString()) {
                                throw new IllegalArgumentException(issueWhere + ".fieldPaths 元素必须是字符串");
                            }
                            paths.add(pathNode.stringValue());
                        }
                    }
                    expectedIssues.add(new ExpectedIssue(
                            requiredText(issueNode, "ruleId", issueWhere),
                            requiredText(issueNode, "code", issueWhere),
                            paths));
                    index++;
                }
            }
            Map<String, Object> fields = ValueCodec.decodeSchemaFields(schema, fieldsNode);
            records.add(new GoldRecord(documentId, optionalText(node, "category", where), fields, expectedIssues));
        }
        return records;
    }

    private String requiredText(JsonNode node, String field, String where) {
        JsonNode value = node.get(field);
        if (value == null || !value.isString() || value.stringValue().isBlank()) {
            throw new IllegalArgumentException(where + "." + field + " 必须是非空字符串");
        }
        return value.stringValue();
    }

    private String optionalText(JsonNode node, String field, String where) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return "";
        }
        if (!value.isString()) {
            throw new IllegalArgumentException(where + "." + field + " 必须是字符串");
        }
        return value.stringValue();
    }

    private JsonNode readJson(ResourceSource source, String relativePath) {
        try (InputStream in = source.open(relativePath)) {
            JsonNode node = EvalJson.MAPPER.readTree(in);
            if (node == null) {
                throw new IllegalArgumentException(relativePath + " 内容为空");
            }
            return node;
        } catch (IOException ex) {
            throw new IllegalArgumentException("无法读取数据集文件 " + relativePath + "：" + ex.getMessage(), ex);
        }
    }

    private String readText(ResourceSource source, String relativePath) {
        try (InputStream in = source.open(relativePath)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalArgumentException("无法读取数据集文件 " + relativePath + "：" + ex.getMessage(), ex);
        }
    }
}
