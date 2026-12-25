package io.github.only1nn.fieldloop.core.engine;

import io.github.only1nn.fieldloop.core.model.ExtractionOutcome;
import io.github.only1nn.fieldloop.core.model.ExtractionOutput;
import io.github.only1nn.fieldloop.core.model.Issue;
import io.github.only1nn.fieldloop.core.model.RepairAttempt;
import io.github.only1nn.fieldloop.core.model.RepairRequest;
import io.github.only1nn.fieldloop.core.model.Usage;
import io.github.only1nn.fieldloop.core.spi.BusinessRule;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExtractionPipelineTest {

    @Test
    void passesCleanOutputAfterNormalizationWithoutCallingRepair() {
        Map<String, Object> values = new LinkedHashMap<>(TestFixtures.validValues());
        values.put("bankName", "  示例银行  ");
        values.put("openingBalance", "¥1,000.00");
        values.put("closingBalance", "1,400.00");
        ExtractionOutput raw = TestFixtures.outputOf(values);
        TestFixtures.ScriptedExtractor extractor = new TestFixtures.ScriptedExtractor().onExtract(() -> raw);
        List<BusinessRule> rules = List.of(TestFixtures.closingBalanceRule("CLOSING_BALANCE", List.of("closingBalance")));

        ExtractionOutcome outcome = TestFixtures.pipeline(extractor, rules, 2).run(TestFixtures.schema(), TestFixtures.doc());

        assertThat(outcome.status()).isEqualTo(ExtractionOutcome.Status.PASS);
        assertThat(outcome.passed()).isTrue();
        assertThat(outcome.initialReport().issues()).isEmpty();
        assertThat(outcome.finalReport().issues()).isEmpty();
        assertThat(outcome.repairLog()).isEmpty();
        assertThat(outcome.errorMessage()).isEmpty();
        assertThat(extractor.extractCalls).isEqualTo(1);
        assertThat(extractor.repairRequests).isEmpty();
        assertThat(outcome.output().valueMap().get("bankName")).isEqualTo("示例银行");
        assertThat(outcome.output().valueMap().get("openingBalance")).isEqualTo(new BigDecimal("1000.00"));
        assertThat(outcome.output().valueMap().get("closingBalance")).isEqualTo(new BigDecimal("1400.00"));
        assertThat(outcome.usage()).isEqualTo(Usage.of(100, 20));
        assertThat(outcome.latencyMs()).isEqualTo(10L);
        // 抽取器返回的原始对象不被规范化或流水线修改
        assertThat(raw.valueMap().get("bankName")).isEqualTo("  示例银行  ");
        assertThat(raw.valueMap().get("openingBalance")).isEqualTo("¥1,000.00");
    }

    @Test
    void repairsByMergingOnlyTargetFieldsAndRecordsAudit() {
        Map<String, Object> wrong = new LinkedHashMap<>(TestFixtures.validValues());
        wrong.put("closingBalance", new BigDecimal("1100.00"));
        ExtractionOutput rawInitial = TestFixtures.outputOf(wrong);
        ExtractionOutput rawRepair = TestFixtures.output(
                "closingBalance", new BigDecimal("1400.00"),
                "bankName", "被篡改银行");
        TestFixtures.ScriptedExtractor extractor = new TestFixtures.ScriptedExtractor()
                .onExtract(() -> rawInitial)
                .onRepair(request -> rawRepair);
        List<BusinessRule> rules = List.of(TestFixtures.closingBalanceRule("CLOSING_BALANCE", List.of("closingBalance")));

        ExtractionOutcome outcome = TestFixtures.pipeline(extractor, rules, 2).run(TestFixtures.schema(), TestFixtures.doc());

        assertThat(outcome.status()).isEqualTo(ExtractionOutcome.Status.REPAIRED);
        assertThat(outcome.passed()).isTrue();
        assertThat(outcome.errorMessage()).isEmpty();
        assertThat(outcome.initialReport().blocking()).hasSize(1);
        assertThat(outcome.finalReport().issues()).isEmpty();
        assertThat(outcome.initialOutput().valueMap().get("closingBalance")).isEqualTo(new BigDecimal("1100.00"));
        assertThat(outcome.output().valueMap().get("closingBalance")).isEqualTo(new BigDecimal("1400.00"));
        assertThat(outcome.output().valueMap().get("bankName")).isEqualTo("示例银行");
        assertThat(rawInitial.valueMap().get("closingBalance")).isEqualTo(new BigDecimal("1100.00"));
        assertThat(outcome.usage()).isEqualTo(new Usage(200, 40, 240));
        assertThat(outcome.latencyMs()).isEqualTo(20L);

        assertThat(extractor.repairRequests).hasSize(1);
        RepairRequest request = extractor.repairRequests.get(0);
        assertThat(request.attempt()).isEqualTo(1);
        assertThat(request.targetPaths()).containsExactly("closingBalance");
        assertThat(request.currentValues()).containsExactly(Map.entry("closingBalance", new BigDecimal("1100.00")));
        assertThat(request.issues()).isEqualTo(outcome.initialReport().blocking());
        assertThat(request.document()).isEqualTo(TestFixtures.doc());

        assertThat(outcome.repairLog()).hasSize(1);
        RepairAttempt attempt = outcome.repairLog().get(0);
        assertThat(attempt.attempt()).isEqualTo(1);
        assertThat(attempt.triggeredIssues()).isEqualTo(outcome.initialReport().blocking());
        assertThat(attempt.targetPaths()).containsExactly("closingBalance");
        assertThat(attempt.beforeValues()).containsExactly(Map.entry("closingBalance", new BigDecimal("1100.00")));
        assertThat(attempt.afterValues()).containsExactly(Map.entry("closingBalance", new BigDecimal("1400.00")));
        assertThat(attempt.resolvedIssues()).extracting(Issue::code).containsExactly("CLOSING_BALANCE_MISMATCH");
        assertThat(attempt.remainingIssues()).isEmpty();
        assertThat(attempt.usage()).isEqualTo(Usage.of(100, 20));
        assertThat(attempt.latencyMs()).isEqualTo(10L);
        assertThat(attempt.progressed()).isTrue();
    }

    @Test
    void stopsImmediatelyWhenRepairDoesNotChangeBlockingSignature() {
        Map<String, Object> wrong = new LinkedHashMap<>(TestFixtures.validValues());
        wrong.put("closingBalance", new BigDecimal("1100.00"));
        ExtractionOutput rawInitial = TestFixtures.outputOf(wrong);
        ExtractionOutput rawRepair = TestFixtures.output("closingBalance", new BigDecimal("1200.00"));
        TestFixtures.ScriptedExtractor extractor = new TestFixtures.ScriptedExtractor()
                .onExtract(() -> rawInitial)
                .onRepair(request -> rawRepair);
        List<BusinessRule> rules = List.of(TestFixtures.closingBalanceRule("CLOSING_BALANCE", List.of("closingBalance")));

        ExtractionOutcome outcome = TestFixtures.pipeline(extractor, rules, 3).run(TestFixtures.schema(), TestFixtures.doc());

        assertThat(outcome.status()).isEqualTo(ExtractionOutcome.Status.NEEDS_REVIEW);
        assertThat(outcome.passed()).isFalse();
        assertThat(outcome.errorMessage()).isEmpty();
        assertThat(extractor.repairRequests).hasSize(1);
        assertThat(outcome.repairLog()).hasSize(1);
        assertThat(outcome.repairLog().get(0).progressed()).isFalse();
        assertThat(outcome.repairLog().get(0).resolvedIssues()).isEmpty();
        assertThat(outcome.repairLog().get(0).remainingIssues()).hasSize(1);
        assertThat(outcome.output().valueMap().get("closingBalance")).isEqualTo(new BigDecimal("1200.00"));
        assertThat(outcome.finalReport().blocking()).extracting(Issue::code).containsExactly("CLOSING_BALANCE_MISMATCH");
        assertThat(outcome.usage()).isEqualTo(new Usage(200, 40, 240));
    }

    @Test
    void stopsAtMaxAttemptsEvenWhenSignatureKeepsChanging() {
        Map<String, Object> missingName = new LinkedHashMap<>(TestFixtures.validValues());
        missingName.put("bankName", null);
        ExtractionOutput rawInitial = TestFixtures.outputOf(missingName);
        ExtractionOutput repairBlank = TestFixtures.output("bankName", "   ");
        ExtractionOutput repairWrongType = TestFixtures.output("bankName", 123);
        TestFixtures.ScriptedExtractor extractor = new TestFixtures.ScriptedExtractor()
                .onExtract(() -> rawInitial)
                .onRepair(request -> repairBlank)
                .onRepair(request -> repairWrongType);

        ExtractionOutcome outcome = TestFixtures.pipeline(extractor, List.of(), 2).run(TestFixtures.schema(), TestFixtures.doc());

        assertThat(outcome.status()).isEqualTo(ExtractionOutcome.Status.NEEDS_REVIEW);
        assertThat(outcome.repairLog()).hasSize(2);
        assertThat(outcome.repairLog()).extracting(RepairAttempt::attempt).containsExactly(1, 2);
        assertThat(outcome.repairLog()).extracting(RepairAttempt::progressed).containsExactly(true, true);
        assertThat(outcome.repairLog().get(0).remainingIssues()).extracting(Issue::code).containsExactly("REQUIRED_BLANK");
        assertThat(outcome.repairLog().get(1).remainingIssues()).extracting(Issue::code).containsExactly("INVALID_STRING");
        assertThat(outcome.repairLog().get(0).resolvedIssues()).extracting(Issue::code).containsExactly("MISSING_FIELD");
        assertThat(outcome.repairLog().get(1).resolvedIssues()).extracting(Issue::code).containsExactly("REQUIRED_BLANK");
        assertThat(extractor.repairRequests).extracting(RepairRequest::attempt).containsExactly(1, 2);
        assertThat(outcome.initialReport().blocking()).extracting(Issue::code).containsExactly("MISSING_FIELD");
        assertThat(outcome.finalReport().blocking()).extracting(Issue::code).containsExactly("INVALID_STRING");
        assertThat(outcome.finalReport().blocking().get(0).fieldPaths()).containsExactly("bankName");
        assertThat(outcome.output().valueMap().get("bankName")).isEqualTo(123);
        assertThat(outcome.initialOutput().valueMap().get("bankName")).isNull();
        assertThat(outcome.usage()).isEqualTo(new Usage(300, 60, 360));
        assertThat(outcome.latencyMs()).isEqualTo(30L);
    }

    @Test
    void needsReviewWithoutRepairWhenRuleHasNoSafeTarget() {
        Map<String, Object> wrong = new LinkedHashMap<>(TestFixtures.validValues());
        wrong.put("closingBalance", new BigDecimal("1100.00"));
        ExtractionOutput rawInitial = TestFixtures.outputOf(wrong);
        TestFixtures.ScriptedExtractor extractor = new TestFixtures.ScriptedExtractor().onExtract(() -> rawInitial);
        List<BusinessRule> rules = List.of(TestFixtures.closingBalanceRule("CLOSING_BALANCE", List.of()));

        ExtractionOutcome outcome = TestFixtures.pipeline(extractor, rules, 2).run(TestFixtures.schema(), TestFixtures.doc());

        assertThat(outcome.status()).isEqualTo(ExtractionOutcome.Status.NEEDS_REVIEW);
        assertThat(outcome.repairLog()).isEmpty();
        assertThat(extractor.repairRequests).isEmpty();
        assertThat(outcome.output()).isEqualTo(outcome.initialOutput());
        assertThat(outcome.finalReport().blocking()).extracting(Issue::code).containsExactly("CLOSING_BALANCE_MISMATCH");
        assertThat(outcome.usage()).isEqualTo(Usage.of(100, 20));
        assertThat(outcome.errorMessage()).isEmpty();
    }

    @Test
    void convertsInitialExceptionToSanitizedErrorOutcome() {
        String fakeKey = "sk-" + "dummySecretValue1234567890";
        String fakeToken = "Bearer " + "dummyToken.abc-123";
        TestFixtures.ScriptedExtractor extractor = new TestFixtures.ScriptedExtractor().onExtract(() -> {
            throw new IllegalStateException("upstream failed api_key=" + fakeKey + " " + fakeToken);
        });

        ExtractionOutcome outcome = TestFixtures.pipeline(extractor, List.of(), 2).run(TestFixtures.schema(), TestFixtures.doc());

        assertThat(outcome.status()).isEqualTo(ExtractionOutcome.Status.ERROR);
        assertThat(outcome.passed()).isFalse();
        assertThat(outcome.initialOutput()).isNull();
        assertThat(outcome.output()).isNull();
        assertThat(outcome.repairLog()).isEmpty();
        assertThat(outcome.usage()).isEqualTo(Usage.ZERO);
        assertThat(outcome.errorMessage()).contains("IllegalStateException").contains("upstream failed").contains("sk-***").contains("Bearer ***");
        assertThat(outcome.errorMessage()).doesNotContain(fakeKey).doesNotContain("dummyToken");
        assertThat(outcome.latencyMs()).isGreaterThanOrEqualTo(0L);
    }

    @Test
    void keepsRootCauseInErrorMessageWhenExceptionIsWrapped() {
        String fakeKey = "sk-" + "dummySecretValue1234567890";
        TestFixtures.ScriptedExtractor extractor = new TestFixtures.ScriptedExtractor().onExtract(() -> {
            throw new RuntimeException("Request failed", new IllegalStateException("Connect timed out " + fakeKey));
        });

        ExtractionOutcome outcome = TestFixtures.pipeline(extractor, List.of(), 2).run(TestFixtures.schema(), TestFixtures.doc());

        assertThat(outcome.status()).isEqualTo(ExtractionOutcome.Status.ERROR);
        assertThat(outcome.errorMessage())
                .contains("RuntimeException: Request failed")
                .contains("cause: IllegalStateException: Connect timed out")
                .contains("sk-***")
                .doesNotContain(fakeKey);
    }

    @Test
    void convertsRepairExceptionToErrorOutcomeKeepingInitialArtifacts() {
        Map<String, Object> wrong = new LinkedHashMap<>(TestFixtures.validValues());
        wrong.put("closingBalance", new BigDecimal("1100.00"));
        ExtractionOutput rawInitial = TestFixtures.outputOf(wrong);
        TestFixtures.ScriptedExtractor extractor = new TestFixtures.ScriptedExtractor()
                .onExtract(() -> rawInitial)
                .onRepair(request -> {
                    throw new IllegalStateException("model timeout");
                });
        List<BusinessRule> rules = List.of(TestFixtures.closingBalanceRule("CLOSING_BALANCE", List.of("closingBalance")));

        ExtractionOutcome outcome = TestFixtures.pipeline(extractor, rules, 2).run(TestFixtures.schema(), TestFixtures.doc());

        assertThat(outcome.status()).isEqualTo(ExtractionOutcome.Status.ERROR);
        assertThat(outcome.errorMessage()).contains("IllegalStateException").contains("model timeout");
        assertThat(outcome.initialOutput()).isNotNull();
        assertThat(outcome.output()).isEqualTo(outcome.initialOutput());
        assertThat(outcome.initialReport().blocking()).hasSize(1);
        assertThat(outcome.finalReport()).isEqualTo(outcome.initialReport());
        assertThat(outcome.repairLog()).isEmpty();
        assertThat(extractor.repairRequests).hasSize(1);
        assertThat(outcome.usage()).isEqualTo(Usage.of(100, 20));
        assertThat(outcome.latencyMs()).isGreaterThanOrEqualTo(10L);
    }

    @Test
    void nullExtractorResultIsErrorAndConstructorRejectsNegativeAttempts() {
        TestFixtures.ScriptedExtractor extractor = new TestFixtures.ScriptedExtractor().onExtract(() -> null);
        ExtractionOutcome outcome = TestFixtures.pipeline(extractor, List.of(), 2).run(TestFixtures.schema(), TestFixtures.doc());
        assertThat(outcome.status()).isEqualTo(ExtractionOutcome.Status.ERROR);
        assertThat(outcome.errorMessage()).contains("抽取器返回了 null");

        assertThatThrownBy(() -> new ExtractionPipeline(extractor, new VerificationEngine(List.of()),
                new TargetedRepairPolicy(List.of()), -1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
