package io.github.only1nn.fieldloop.eval;

import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.eval.metrics.FieldComparator;
import io.github.only1nn.fieldloop.eval.metrics.FieldComparison;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 描述：FieldComparator 语义相等、缺失/多余、数值尺度、列表项对齐与失配描述测试。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
class FieldComparatorTest {

    private final ExtractionSchema schema = EvalFixtures.schema();
    private final FieldComparator comparator = new FieldComparator();

    private Map<String, Object> expected() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", "Alice");
        map.put("amount", new BigDecimal("10.0"));
        map.put("items", List.of(
                Map.of("label", "x", "value", new BigDecimal("4")),
                Map.of("label", "y", "value", new BigDecimal("6"))));
        return map;
    }

    @Test
    void numericScaleDifferenceAndMatchingListsAreExact() {
        Map<String, Object> actual = new LinkedHashMap<>(expected());
        actual.put("amount", new BigDecimal("10.00"));
        FieldComparison comparison = comparator.compare(schema, expected(), actual);

        assertThat(comparison.exactMatch()).isTrue();
        assertThat(comparison.mismatches()).isEmpty();
        assertThat(comparison.tp()).isEqualTo(6);
        assertThat(comparison.fp()).isZero();
        assertThat(comparison.fn()).isZero();
        assertThat(comparison.counts().keySet()).containsExactly("name", "amount", "items[].label", "items[].value");
        assertThat(comparison.counts().get("items[].value").tp()).isEqualTo(2);
    }

    @Test
    void wrongValueCountsAsBothFpAndFn() {
        Map<String, Object> actual = new LinkedHashMap<>(expected());
        actual.put("amount", new BigDecimal("11.00"));
        FieldComparison comparison = comparator.compare(schema, expected(), actual);

        assertThat(comparison.exactMatch()).isFalse();
        assertThat(comparison.counts().get("amount").tp()).isZero();
        assertThat(comparison.counts().get("amount").fp()).isEqualTo(1);
        assertThat(comparison.counts().get("amount").fn()).isEqualTo(1);
        assertThat(comparison.fp()).isEqualTo(1);
        assertThat(comparison.fn()).isEqualTo(1);
        assertThat(comparison.mismatches()).singleElement().asString().contains("amount", "expected=10.0", "actual=11.00");
    }

    @Test
    void missingAndExtraTopLevelFieldsAreDescribed() {
        Map<String, Object> actual = new LinkedHashMap<>(expected());
        actual.remove("name");
        actual.put("extra", "x");
        FieldComparison comparison = comparator.compare(schema, expected(), actual);

        assertThat(comparison.exactMatch()).isFalse();
        assertThat(comparison.counts().get("name").fn()).isEqualTo(1);
        assertThat(comparison.counts().get("extra").fp()).isEqualTo(1);
        assertThat(comparison.mismatches()).contains("name: expected=Alice, actual=<missing>",
                "extra: expected=<absent>, actual=x");
    }

    @Test
    void missingListItemIsCountedAsFnAndExtraListItemAsFp() {
        Map<String, Object> missingActual = new LinkedHashMap<>(expected());
        missingActual.put("items", List.of(Map.of("label", "x", "value", new BigDecimal("4"))));
        FieldComparison missing = comparator.compare(schema, expected(), missingActual);

        assertThat(missing.exactMatch()).isFalse();
        assertThat(missing.counts().get("items[].label").tp()).isEqualTo(1);
        assertThat(missing.counts().get("items[].label").fn()).isEqualTo(1);
        assertThat(missing.counts().get("items[].label").fp()).isZero();
        assertThat(missing.mismatches()).anyMatch(text -> text.contains("items[1].label"));

        Map<String, Object> extraActual = new LinkedHashMap<>(expected());
        List<Map<String, Object>> items = new ArrayList<>();
        items.add(Map.of("label", "x", "value", new BigDecimal("4")));
        items.add(Map.of("label", "y", "value", new BigDecimal("6")));
        items.add(Map.of("label", "z", "value", new BigDecimal("9")));
        extraActual.put("items", items);
        FieldComparison extra = comparator.compare(schema, expected(), extraActual);

        assertThat(extra.exactMatch()).isFalse();
        assertThat(extra.counts().get("items[].label").tp()).isEqualTo(2);
        assertThat(extra.counts().get("items[].label").fp()).isEqualTo(1);
        assertThat(extra.counts().get("items[].label").fn()).isZero();
        assertThat(extra.mismatches()).anyMatch(text -> text.contains("items[2].label") && text.contains("expected=<absent>"));
    }
}
