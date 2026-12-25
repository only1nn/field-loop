package io.github.only1nn.fieldloop.core.engine;

import io.github.only1nn.fieldloop.core.model.ExtractedField;
import io.github.only1nn.fieldloop.core.model.ExtractionOutput;
import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.model.FieldDefinition;
import io.github.only1nn.fieldloop.core.model.Usage;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class OutputNormalizerTest {

    private final OutputNormalizer normalizer = new OutputNormalizer();

    @Test
    void normalizesSupportedTypesWithoutMutatingInput() {
        ExtractionSchema schema = new ExtractionSchema("mixed", "1", "{}", List.of(
                FieldDefinition.string("name", true, "名称"),
                FieldDefinition.decimal("amount", true, "金额", 2),
                FieldDefinition.date("day", true, "日期"),
                FieldDefinition.enumString("currency", true, "币种", List.of("CNY", "USD")),
                FieldDefinition.bool("active", false, "有效"),
                FieldDefinition.integer("count", false, "数量"),
                FieldDefinition.list("items", false, "明细", List.of(
                        FieldDefinition.date("day", true, "日期"),
                        FieldDefinition.decimal("amount", true, "金额", 2)))));

        Map<String, Object> item = new LinkedHashMap<>();
        item.put("day", "2026/01/02");
        item.put("amount", "￥1,000");
        List<Map<String, Object>> items = new ArrayList<>();
        items.add(item);
        List<ExtractedField> rawFields = new ArrayList<>(List.of(
                new ExtractedField("extra", " keep ", null, "p:extra", 0.5d),
                new ExtractedField("count", "42", null, "p:count", 0.8d),
                new ExtractedField("items", items, null, "p:items", 0.8d),
                new ExtractedField("currency", "usd", null, "p:currency", 0.8d),
                new ExtractedField("day", "2026.01.05", null, "p:day", 0.8d),
                new ExtractedField("amount", "¥1,234.50", null, "p:amount", 0.8d),
                new ExtractedField("name", "  张三  ", null, "p:name", 0.8d),
                new ExtractedField("active", "TRUE", null, "p:active", 0.8d)));
        ExtractionOutput raw = new ExtractionOutput("mixed", "1", rawFields, Usage.ZERO, 0L, "fake", "fake");

        ExtractionOutput normalized = normalizer.normalize(schema, raw);

        assertThat(normalized.fields()).extracting(ExtractedField::path)
                .containsExactly("name", "amount", "day", "currency", "active", "count", "items", "extra");
        Map<String, Object> values = normalized.valueMap();
        assertThat(values.get("name")).isEqualTo("张三");
        assertThat(values.get("amount")).isEqualTo(new BigDecimal("1234.50"));
        assertThat(values.get("day")).isEqualTo(LocalDate.of(2026, 1, 5));
        assertThat(values.get("currency")).isEqualTo("USD");
        assertThat(values.get("active")).isEqualTo(Boolean.TRUE);
        assertThat(values.get("count")).isEqualTo(42L);
        // 未知字段不做任何规范化，原样保留并给出 WARNING
        assertThat(values.get("extra")).isEqualTo(" keep ");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> normalizedItems = (List<Map<String, Object>>) values.get("items");
        assertThat(normalizedItems).hasSize(1);
        assertThat(normalizedItems.get(0).get("day")).isEqualTo(LocalDate.of(2026, 1, 2));
        assertThat(normalizedItems.get(0).get("amount")).isEqualTo(new BigDecimal("1000"));

        // 原始输出及其嵌套集合不被修改
        assertThat(raw.valueMap().get("name")).isEqualTo("  张三  ");
        assertThat(raw.valueMap().get("amount")).isEqualTo("¥1,234.50");
        assertThat(raw.valueMap().get("currency")).isEqualTo("usd");
        assertThat(item.get("day")).isEqualTo("2026/01/02");
        assertThat(item.get("amount")).isEqualTo("￥1,000");
        assertThat(raw.findField("amount").orElseThrow().rawValue()).isNull();
        assertThat(normalized.findField("amount").orElseThrow().rawValue()).isEqualTo("¥1,234.50");
        assertThat(normalized.findField("name").orElseThrow().provenance()).isEqualTo("p:name");
    }

    @Test
    void leavesUnparseableOrUnsupportedValuesUntouched() {
        ExtractionSchema schema = new ExtractionSchema("types", "1", "{}", List.of(
                FieldDefinition.decimal("money", true, "金额", 2),
                FieldDefinition.date("day", true, "日期"),
                FieldDefinition.integer("count", false, "数量"),
                FieldDefinition.bool("active", false, "有效")));
        ExtractionOutput raw = TestFixtures.output(
                "money", Double.valueOf(1.5d),
                "day", "2026-02-30",
                "count", "12x",
                "active", "yes");

        ExtractionOutput normalized = normalizer.normalize(schema, raw);

        assertThat(normalized.valueMap().get("money")).isEqualTo(1.5d);
        assertThat(normalized.valueMap().get("day")).isEqualTo("2026-02-30");
        assertThat(normalized.valueMap().get("count")).isEqualTo("12x");
        assertThat(normalized.valueMap().get("active")).isEqualTo("yes");
    }

    @Test
    void decimalAndDateSupportExplicitConvenienceFormats() {
        ExtractionSchema schema = new ExtractionSchema("formats", "1", "{}", List.of(
                FieldDefinition.decimal("a", true, "金额", 2),
                FieldDefinition.decimal("b", true, "金额", 2),
                FieldDefinition.date("d1", true, "日期"),
                FieldDefinition.date("d2", true, "日期"),
                FieldDefinition.date("d3", true, "日期")));
        ExtractionOutput raw = TestFixtures.output(
                "a", " 1,234,567.89 ",
                "b", "$ -0.50",
                "d1", "20260105",
                "d2", "2026/12/31",
                "d3", "2026.07.09");

        ExtractionOutput normalized = normalizer.normalize(schema, raw);

        assertThat(normalized.valueMap().get("a")).isEqualTo(new BigDecimal("1234567.89"));
        assertThat(normalized.valueMap().get("b")).isEqualTo(new BigDecimal("-0.50"));
        assertThat(normalized.valueMap().get("d1")).isEqualTo(LocalDate.of(2026, 1, 5));
        assertThat(normalized.valueMap().get("d2")).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(normalized.valueMap().get("d3")).isEqualTo(LocalDate.of(2026, 7, 9));
    }
}
