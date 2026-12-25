package io.github.only1nn.fieldloop.eval;

import io.github.only1nn.fieldloop.core.model.FieldDefinition;
import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 描述：评测 JSON 与 Schema 类型之间的转换与语义值比较；无法按目标类型转换的值保留为原值，交由确定性校验报错。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class ValueCodec {

    private ValueCodec() {
    }

    /**
     * 描述：把一组 JSON 字段按 Schema 解码为 Java 值（未知字段忽略）。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public static Map<String, Object> decodeSchemaFields(ExtractionSchema schema, JsonNode fieldsNode) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (FieldDefinition definition : schema.fields()) {
            JsonNode node = fieldsNode != null && fieldsNode.isObject() ? fieldsNode.get(definition.path()) : null;
            if (node != null && !node.isNull()) {
                values.put(definition.path(), decodeField(definition, node));
            }
        }
        return values;
    }

    /**
     * 描述：按字段定义解码单个 JSON 值。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public static Object decodeField(FieldDefinition definition, JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        return switch (definition.type()) {
            case STRING -> node.isString() ? node.stringValue() : natural(node);
            case DECIMAL -> decodeDecimal(node);
            case DATE -> decodeDate(node);
            case INTEGER -> decodeInteger(node);
            case BOOLEAN -> node.isBoolean() ? node.booleanValue() : natural(node);
            case LIST -> decodeList(definition, node);
        };
    }

    private static Object decodeDecimal(JsonNode node) {
        if (node.isNumber()) {
            return node.decimalValue();
        }
        if (node.isString()) {
            String trimmed = node.stringValue().trim();
            if (trimmed.isEmpty()) {
                return trimmed;
            }
            try {
                return new BigDecimal(trimmed);
            } catch (NumberFormatException ex) {
                return trimmed;
            }
        }
        return natural(node);
    }

    private static Object decodeDate(JsonNode node) {
        if (node.isString()) {
            String trimmed = node.stringValue().trim();
            try {
                return LocalDate.parse(trimmed);
            } catch (DateTimeParseException ex) {
                return trimmed;
            }
        }
        return natural(node);
    }

    private static Object decodeInteger(JsonNode node) {
        if (node.isIntegralNumber()) {
            return node.longValue();
        }
        if (node.isString()) {
            String trimmed = node.stringValue().trim();
            try {
                return Long.parseLong(trimmed);
            } catch (NumberFormatException ex) {
                return trimmed;
            }
        }
        return natural(node);
    }

    private static Object decodeList(FieldDefinition definition, JsonNode node) {
        if (!node.isArray()) {
            return natural(node);
        }
        List<Object> result = new ArrayList<>();
        for (JsonNode item : node) {
            if (item.isObject()) {
                Map<String, Object> map = new LinkedHashMap<>();
                for (Map.Entry<String, JsonNode> property : item.properties()) {
                    map.put(property.getKey(), natural(property.getValue()));
                }
                for (FieldDefinition itemDefinition : definition.itemFields()) {
                    JsonNode valueNode = item.get(itemDefinition.path());
                    if (valueNode != null && !valueNode.isNull()) {
                        map.put(itemDefinition.path(), decodeField(itemDefinition, valueNode));
                    }
                }
                result.add(map);
            } else {
                result.add(natural(item));
            }
        }
        return result;
    }

    /**
     * 描述：把 JsonNode 转为自然 Java 值（字符串/长整型/小数/布尔/列表/映射），用于未知字段或类型错误时的原样保留。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public static Object natural(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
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
            return node.decimalValue();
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
        return node.toString();
    }

    /**
     * 描述：语义比较两个值：BigDecimal/数字按数值比较，List/Map 递归比较，其余按 equals。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public static boolean valuesEqual(Object expected, Object actual) {
        if (expected == actual) {
            return true;
        }
        if (expected == null || actual == null) {
            return false;
        }
        if (expected instanceof Number left && actual instanceof Number right) {
            return new BigDecimal(left.toString()).compareTo(new BigDecimal(right.toString())) == 0;
        }
        if (expected instanceof List<?> left && actual instanceof List<?> right) {
            if (left.size() != right.size()) {
                return false;
            }
            for (int i = 0; i < left.size(); i++) {
                if (!valuesEqual(left.get(i), right.get(i))) {
                    return false;
                }
            }
            return true;
        }
        if (expected instanceof Map<?, ?> left && actual instanceof Map<?, ?> right) {
            if (!left.keySet().equals(right.keySet())) {
                return false;
            }
            for (Object key : left.keySet()) {
                if (!valuesEqual(left.get(key), right.get(key))) {
                    return false;
                }
            }
            return true;
        }
        return expected.equals(actual);
    }

    /**
     * 描述：面向报告的可读值展示。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public static String display(Object value) {
        if (value == null) {
            return "<null>";
        }
        if (value instanceof BigDecimal decimal) {
            return decimal.toPlainString();
        }
        return String.valueOf(value);
    }
}
