package io.github.only1nn.fieldloop.core.engine;

import io.github.only1nn.fieldloop.core.model.DocumentInput;
import io.github.only1nn.fieldloop.core.model.ExtractedField;
import io.github.only1nn.fieldloop.core.model.ExtractionOutput;
import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.model.FieldDefinition;
import io.github.only1nn.fieldloop.core.model.Issue;
import io.github.only1nn.fieldloop.core.model.Severity;
import io.github.only1nn.fieldloop.core.model.VerificationReport;
import io.github.only1nn.fieldloop.core.spi.BusinessRule;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class VerificationEngineTest {

    private final DocumentInput document = TestFixtures.doc();

    @Test
    void validOutputPassesWithoutIssues() {
        VerificationEngine engine = new VerificationEngine(List.of(TestFixtures.closingBalanceRule("CLOSING_BALANCE", List.of("closingBalance"))));
        VerificationReport report = engine.verify(TestFixtures.schema(), document, TestFixtures.validOutput());

        assertThat(report.issues()).isEmpty();
        assertThat(report.hasBlocking()).isFalse();
        assertThat(report.blockingSignature()).isEmpty();
    }

    @Test
    void reportsMissingBlankInvalidTypeEnumAndUnknownField() {
        VerificationEngine engine = new VerificationEngine(List.of());
        ExtractionOutput output = TestFixtures.output(
                "bankName", "   ",
                "accountNo", null,
                "customerName", "张三",
                "statementPeriodStart", "not-a-date",
                "statementPeriodEnd", LocalDate.of(2026, 1, 31),
                "currency", "EUR",
                "openingBalance", Double.valueOf(1.5d),
                "closingBalance", new BigDecimal("1400.00"),
                "transactions", List.of(),
                "extra", "x");

        VerificationReport report = engine.verify(TestFixtures.schema(), document, output);

        assertThat(report.blocking()).extracting(Issue::code).containsExactlyInAnyOrder(
                "REQUIRED_BLANK", "MISSING_FIELD", "INVALID_DATE", "ENUM_VALUE_NOT_ALLOWED", "INVALID_DECIMAL");
        assertThat(report.blocking()).allMatch(issue -> issue.ruleId().equals("SCHEMA"));
        assertThat(report.warnings()).extracting(Issue::code).containsExactly("UNKNOWN_FIELD");
        assertThat(report.warnings()).extracting(Issue::severity).containsOnly(Severity.WARNING);
        assertThat(report.blocking()).extracting(Issue::fieldPaths)
                .contains(List.of("bankName"), List.of("accountNo"), List.of("statementPeriodStart"),
                        List.of("currency"), List.of("openingBalance"));
        assertThat(report.blockingSignatures()).hasSize(5);
        assertThat(report.blockingSignature()).contains("SCHEMA|ENUM_VALUE_NOT_ALLOWED|currency");
    }

    @Test
    void enforcesDecimalScaleRangeAndReportsEachViolation() {
        ExtractionSchema schema = new ExtractionSchema(TestFixtures.SCHEMA_ID, TestFixtures.SCHEMA_VERSION, "{}", List.of(
                FieldDefinition.decimal("value", true, "金额", 2, BigDecimal.ZERO, new BigDecimal("1000"))));
        VerificationEngine engine = new VerificationEngine(List.of());

        VerificationReport tooPrecise = engine.verify(schema, document, TestFixtures.output("value", new BigDecimal("1.005")));
        assertThat(tooPrecise.blocking()).extracting(Issue::code).containsExactly("DECIMAL_SCALE_EXCEEDED");

        VerificationReport trailingZeros = engine.verify(schema, document, TestFixtures.output("value", new BigDecimal("1.000")));
        assertThat(trailingZeros.issues()).isEmpty();

        VerificationReport below = engine.verify(schema, document, TestFixtures.output("value", new BigDecimal("-0.01")));
        assertThat(below.blocking()).extracting(Issue::code).containsExactly("DECIMAL_OUT_OF_RANGE");

        VerificationReport both = engine.verify(schema, document, TestFixtures.output("value", new BigDecimal("1000.001")));
        assertThat(both.blocking()).extracting(Issue::code)
                .containsExactlyInAnyOrder("DECIMAL_OUT_OF_RANGE", "DECIMAL_SCALE_EXCEEDED");
        assertThat(both.blocking()).extracting(Issue::message).anyMatch(message -> message.contains("超过上限"));
    }

    @Test
    void enforcesStringLengthBooleanIntegerAndListConstraints() {
        ExtractionSchema schema = new ExtractionSchema(TestFixtures.SCHEMA_ID, TestFixtures.SCHEMA_VERSION, "{}", List.of(
                FieldDefinition.string("name", true, "名称", 2, 4),
                FieldDefinition.bool("flag", false, "布尔"),
                FieldDefinition.integer("count", false, "整数")));
        VerificationEngine engine = new VerificationEngine(List.of());

        VerificationReport report = engine.verify(schema, document, TestFixtures.output(
                "name", "x",
                "flag", "true",
                "count", "12"));
        assertThat(report.blocking()).extracting(Issue::code).containsExactlyInAnyOrder("STRING_TOO_SHORT", "INVALID_BOOLEAN", "INVALID_INTEGER");

        VerificationReport tooLong = engine.verify(schema, document, TestFixtures.output("name", "12345"));
        assertThat(tooLong.blocking()).extracting(Issue::code).containsExactly("STRING_TOO_LONG");

        VerificationReport badList = new VerificationEngine(List.of()).verify(TestFixtures.schema(), document, TestFixtures.output(
                "bankName", "示例银行",
                "accountNo", "6222",
                "customerName", "张三",
                "statementPeriodStart", "2026-01-01",
                "statementPeriodEnd", "2026-01-31",
                "currency", "CNY",
                "openingBalance", new BigDecimal("1000.00"),
                "closingBalance", new BigDecimal("1400.00"),
                "transactions", List.of("bad", Map.of("description", "缺日期", "amount", "oops", "balance", new BigDecimal("1.00")))));
        assertThat(badList.blocking()).extracting(Issue::code)
                .contains("INVALID_LIST_ITEM", "MISSING_FIELD", "INVALID_DECIMAL");
        assertThat(badList.blocking()).extracting(Issue::fieldPaths)
                .contains(List.of("transactions[0]"), List.of("transactions[1].date"), List.of("transactions[1].amount"));
    }

    @Test
    void runsOnlyBusinessRulesMatchingSchemaAndVersion() {
        Map<String, Object> wrongClosing = new LinkedHashMap<>(TestFixtures.validValues());
        wrongClosing.put("closingBalance", new BigDecimal("1500.00"));
        ExtractionOutput output = TestFixtures.outputOf(wrongClosing);

        VerificationReport mismatch = new VerificationEngine(List.of(TestFixtures.closingBalanceRule("CLOSING_BALANCE", List.of("closingBalance"))))
                .verify(TestFixtures.schema(), document, output);
        assertThat(mismatch.blocking()).hasSize(1);
        Issue issue = mismatch.blocking().get(0);
        assertThat(issue.ruleId()).isEqualTo("CLOSING_BALANCE");
        assertThat(issue.code()).isEqualTo("CLOSING_BALANCE_MISMATCH");
        assertThat(issue.fieldPaths()).containsExactly("closingBalance", "transactions");
        assertThat(issue.expected()).isEqualTo("1400.00");
        assertThat(issue.actual()).isEqualTo("1500.00");

        BusinessRule otherVersion = new TestFixtures.SimpleRule("OTHER_VERSION", "9.9", List.of("closingBalance"), "RULE_X", List.of("closingBalance"));
        VerificationReport skipped = new VerificationEngine(List.of(otherVersion)).verify(TestFixtures.schema(), document, output);
        assertThat(skipped.issues()).isEmpty();

        Map<String, Object> otherSchemaValues = new LinkedHashMap<>(TestFixtures.validValues());
        otherSchemaValues.put("closingBalance", new BigDecimal("1500.00"));
        VerificationReport wrongSchemaRule = new VerificationEngine(List.of(new BusinessRule() {
            @Override
            public String id() {
                return "OTHER_SCHEMA";
            }

            @Override
            public String schemaId() {
                return "another_schema";
            }

            @Override
            public String schemaVersion() {
                return TestFixtures.SCHEMA_VERSION;
            }

            @Override
            public List<Issue> check(io.github.only1nn.fieldloop.core.spi.RuleContext context) {
                return List.of(new Issue("NEVER", Severity.BLOCKING, id(), List.of("closingBalance"), "不应执行", null, null));
            }
        })).verify(TestFixtures.schema(), document, TestFixtures.outputOf(otherSchemaValues));
        assertThat(wrongSchemaRule.issues()).isEmpty();
    }

    @Test
    void verificationIsReadOnly() {
        ExtractionOutput output = TestFixtures.validOutput();
        List<ExtractedField> before = new ArrayList<>(output.fields());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> transactionsBefore = new ArrayList<>((List<Map<String, Object>>) output.valueMap().get("transactions"));

        new VerificationEngine(List.of(TestFixtures.closingBalanceRule("CLOSING_BALANCE", List.of("closingBalance"))))
                .verify(TestFixtures.schema(), document, output);

        assertThat(output.fields()).containsExactlyElementsOf(before);
        assertThat(output.valueMap().get("transactions")).isEqualTo(transactionsBefore);
        assertThat(output.valueMap().get("closingBalance")).isEqualTo(new BigDecimal("1400.00"));
    }
}
