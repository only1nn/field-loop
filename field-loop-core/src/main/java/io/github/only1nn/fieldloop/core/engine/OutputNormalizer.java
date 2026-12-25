package io.github.only1nn.fieldloop.core.engine;

import io.github.only1nn.fieldloop.core.model.ExtractedField;
import io.github.only1nn.fieldloop.core.model.ExtractionOutput;
import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.model.FieldDefinition;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 描述：按字段类型做确定性的格式规范化（不改义、不修饰、不修改输入对象）；无法规范化的值原样保留，由校验器报错。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class OutputNormalizer {

    private static final Pattern DECIMAL_PATTERN = Pattern.compile("^[+-]?\\d+(?:\\.\\d+)?$");
    private static final Pattern INTEGER_PATTERN = Pattern.compile("^[+-]?\\d+$");
    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("uuuu/MM/dd").withResolverStyle(ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("uuuu.MM.dd").withResolverStyle(ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT));

    /**
     * 描述：规范化抽取输出：逐字段按 Schema 类型规范化，字段顺序按 Schema 排列，未知字段保留并追加在后。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public ExtractionOutput normalize(ExtractionSchema schema, ExtractionOutput output) {
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(output, "output");
        Map<String, ExtractedField> normalized = new LinkedHashMap<>();
        for (ExtractedField field : output.fields()) {
            FieldDefinition definition = schema.field(field.path());
            Object original = field.value();
            Object value = original;
            Object rawValue = field.rawValue() != null ? field.rawValue() : original;
            if (definition != null && original != null) {
                value = normalizeValue(definition, original);
            }
            normalized.put(field.path(), new ExtractedField(field.path(), value, rawValue, field.provenance(), field.confidence()));
        }
        List<ExtractedField> ordered = new ArrayList<>();
        for (FieldDefinition definition : schema.fields()) {
            ExtractedField field = normalized.remove(definition.path());
            if (field != null) {
                ordered.add(field);
            }
        }
        ordered.addAll(normalized.values());
        return new ExtractionOutput(
                output.schemaId(),
                output.schemaVersion(),
                ordered,
                output.usage(),
                output.latencyMs(),
                output.extractor(),
                output.model());
    }

    /**
     * 描述：按字段类型规范化单个值；无法解析的值原样返回，不抛异常。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public Object normalizeValue(FieldDefinition definition, Object value) {
        Objects.requireNonNull(definition, "definition");
        if (value == null) {
            return null;
        }
        return switch (definition.type()) {
            case STRING -> normalizeString(definition, value);
            case DECIMAL -> normalizeDecimal(value);
            case DATE -> normalizeDate(value);
            case INTEGER -> normalizeInteger(value);
            case BOOLEAN -> normalizeBoolean(value);
            case LIST -> normalizeList(definition, value);
        };
    }

    private Object normalizeString(FieldDefinition definition, Object value) {
        if (!(value instanceof String text)) {
            return value;
        }
        String trimmed = text.trim();
        if (!definition.allowedValues().isEmpty()) {
            for (String allowed : definition.allowedValues()) {
                if (allowed.equalsIgnoreCase(trimmed)) {
                    return allowed;
                }
            }
        }
        return trimmed;
    }

    private Object normalizeDecimal(Object value) {
        if (value instanceof BigDecimal) {
            return value;
        }
        if (value instanceof BigInteger integer) {
            return new BigDecimal(integer);
        }
        if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) {
            return BigDecimal.valueOf(((Number) value).longValue());
        }
        if (value instanceof String text) {
            String cleaned = text.trim()
                    .replace("¥", "")
                    .replace("￥", "")
                    .replace("$", "")
                    .replace(" ", "")
                    .replace(",", "")
                    .replace("，", "");
            if (!DECIMAL_PATTERN.matcher(cleaned).matches()) {
                return value;
            }
            try {
                return new BigDecimal(cleaned);
            } catch (NumberFormatException ex) {
                return value;
            }
        }
        return value;
    }

    private Object normalizeDate(Object value) {
        if (value instanceof LocalDate) {
            return value;
        }
        if (!(value instanceof String text)) {
            return value;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return value;
        }
        for (DateTimeFormatter formatter : DATE_FORMATS) {
            try {
                return LocalDate.parse(trimmed, formatter);
            } catch (DateTimeParseException ignored) {
                // 尝试下一种明确支持的格式
            }
        }
        return value;
    }

    private Object normalizeInteger(Object value) {
        if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) {
            return value;
        }
        if (value instanceof String text) {
            String trimmed = text.trim();
            if (!INTEGER_PATTERN.matcher(trimmed).matches()) {
                return value;
            }
            try {
                return Long.parseLong(trimmed);
            } catch (NumberFormatException ex) {
                return value;
            }
        }
        return value;
    }

    private Object normalizeBoolean(Object value) {
        if (value instanceof Boolean) {
            return value;
        }
        if (value instanceof String text) {
            String trimmed = text.trim();
            if ("true".equalsIgnoreCase(trimmed)) {
                return Boolean.TRUE;
            }
            if ("false".equalsIgnoreCase(trimmed)) {
                return Boolean.FALSE;
            }
        }
        return value;
    }

    private Object normalizeList(FieldDefinition definition, Object value) {
        if (!(value instanceof List<?> source)) {
            return value;
        }
        List<Object> result = new ArrayList<>();
        for (Object item : source) {
            if (item instanceof Map<?, ?> map) {
                Map<String, Object> copy = new LinkedHashMap<>();
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    copy.put(String.valueOf(entry.getKey()), entry.getValue());
                }
                for (FieldDefinition itemDefinition : definition.itemFields()) {
                    if (copy.containsKey(itemDefinition.path()) && copy.get(itemDefinition.path()) != null) {
                        copy.put(itemDefinition.path(), normalizeValue(itemDefinition, copy.get(itemDefinition.path())));
                    }
                }
                result.add(copy);
            } else {
                result.add(item);
            }
        }
        return result;
    }
}
