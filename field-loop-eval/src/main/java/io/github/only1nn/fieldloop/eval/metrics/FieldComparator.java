package io.github.only1nn.fieldloop.eval.metrics;

import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.model.FieldDefinition;
import io.github.only1nn.fieldloop.core.model.FieldType;
import io.github.only1nn.fieldloop.eval.ValueCodec;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 描述：按 Schema 逐字段槽对比期望值与实际值，生成 TP/FP/FN 计数与失配描述；列表子字段按虚拟路径展开、按位置一一对齐。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class FieldComparator {

    /**
     * 描述：对比两组按 Schema 组织的值；数值比较用 BigDecimal.compareTo，避免尺度差异误判。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public FieldComparison compare(ExtractionSchema schema, Map<String, Object> expected, Map<String, Object> actual) {
        Objects.requireNonNull(schema, "schema");
        Map<String, Object> expectedValues = expected == null ? Map.of() : expected;
        Map<String, Object> actualValues = actual == null ? Map.of() : actual;
        Map<String, FieldCounts> counts = new LinkedHashMap<>();
        List<String> mismatches = new ArrayList<>();

        for (FieldDefinition field : schema.fields()) {
            if (field.type() == FieldType.LIST && !field.itemFields().isEmpty()) {
                List<Object> expectedItems = asList(expectedValues.get(field.path()));
                List<Object> actualItems = asList(actualValues.get(field.path()));
                int size = Math.max(expectedItems.size(), actualItems.size());
                for (int index = 0; index < size; index++) {
                    Object expectedItem = index < expectedItems.size() ? expectedItems.get(index) : null;
                    Object actualItem = index < actualItems.size() ? actualItems.get(index) : null;
                    for (FieldDefinition itemField : field.itemFields()) {
                        String slot = field.path() + "[]." + itemField.path();
                        String displayPath = field.path() + "[" + index + "]." + itemField.path();
                        Object expectedValue = itemValue(expectedItem, itemField.path());
                        Object actualValue = itemValue(actualItem, itemField.path());
                        compareSlot(counts, mismatches, slot, displayPath, expectedValue, actualValue);
                    }
                }
            } else {
                compareSlot(counts, mismatches, field.path(), field.path(),
                        expectedValues.get(field.path()), actualValues.get(field.path()));
            }
        }
        for (Map.Entry<String, Object> entry : actualValues.entrySet()) {
            if (schema.field(entry.getKey()) == null && entry.getValue() != null) {
                FieldCounts countsForField = counts.computeIfAbsent(entry.getKey(), key -> new FieldCounts(key, 0, 0, 0));
                counts.put(entry.getKey(), countsForField.plus(0, 1, 0));
                mismatches.add(entry.getKey() + ": expected=<absent>, actual=" + ValueCodec.display(entry.getValue()));
            }
        }
        return new FieldComparison(counts, mismatches);
    }

    private void compareSlot(Map<String, FieldCounts> counts, List<String> mismatches, String slot, String displayPath,
                             Object expected, Object actual) {
        if (expected == null && actual == null) {
            return;
        }
        FieldCounts current = counts.computeIfAbsent(slot, key -> new FieldCounts(key, 0, 0, 0));
        if (expected != null && actual != null) {
            if (ValueCodec.valuesEqual(expected, actual)) {
                counts.put(slot, current.plus(1, 0, 0));
            } else {
                counts.put(slot, current.plus(0, 1, 1));
                mismatches.add(displayPath + ": expected=" + ValueCodec.display(expected) + ", actual=" + ValueCodec.display(actual));
            }
        } else if (expected != null) {
            counts.put(slot, current.plus(0, 0, 1));
            mismatches.add(displayPath + ": expected=" + ValueCodec.display(expected) + ", actual=<missing>");
        } else {
            counts.put(slot, current.plus(0, 1, 0));
            mismatches.add(displayPath + ": expected=<absent>, actual=" + ValueCodec.display(actual));
        }
    }

    private List<Object> asList(Object value) {
        if (value == null) {
            return List.of();
        }
        if (value instanceof List<?> list) {
            return new ArrayList<>(list);
        }
        return Collections.singletonList(value);
    }

    private Object itemValue(Object item, String name) {
        if (item instanceof Map<?, ?> map) {
            return map.get(name);
        }
        return null;
    }
}
