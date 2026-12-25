package io.github.only1nn.fieldloop.core.engine;

import io.github.only1nn.fieldloop.core.model.Issue;
import io.github.only1nn.fieldloop.core.model.RepairRequest;
import io.github.only1nn.fieldloop.core.model.Severity;
import io.github.only1nn.fieldloop.core.model.VerificationReport;
import io.github.only1nn.fieldloop.core.spi.BusinessRule;
import io.github.only1nn.fieldloop.core.spi.RepairPlanContext;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class TargetedRepairPolicyTest {

    private RepairPlanContext context(VerificationReport report, int attemptsUsed, int maxAttempts, List<BusinessRule> rules) {
        return new RepairPlanContext(TestFixtures.schema(), TestFixtures.doc(), TestFixtures.validOutput(),
                report, attemptsUsed, maxAttempts);
    }

    @Test
    void plansOnlySafeTopLevelTargetsFromBlockingIssuesAndDeduplicatesInOrder() {
        List<BusinessRule> rules = List.of(TestFixtures.closingBalanceRule(
                "CLOSING_BALANCE", List.of("openingBalance", "closingBalance", "transactions")));
        VerificationReport report = new VerificationReport(List.of(
                new Issue("INVALID_DECIMAL", Severity.BLOCKING, "SCHEMA", List.of("transactions[2].amount"), "bad", null, null),
                new Issue("CLOSING_BALANCE_MISMATCH", Severity.BLOCKING, "CLOSING_BALANCE",
                        List.of("closingBalance", "transactions"), "mismatch", null, null),
                new Issue("ENUM_VALUE_NOT_ALLOWED", Severity.BLOCKING, "SCHEMA", List.of("currency"), "bad", null, null)));
        VerificationReport withWarning = new VerificationReport(concat(report.issues(),
                new Issue("UNKNOWN_FIELD", Severity.WARNING, "SCHEMA", List.of("extra"), "warning", null, null)));

        RepairRequest plan = new TargetedRepairPolicy(rules)
                .plan(context(withWarning, 0, 2, rules)).orElseThrow();

        assertThat(plan.targetPaths()).containsExactly("transactions", "openingBalance", "closingBalance", "currency");
        assertThat(plan.attempt()).isEqualTo(1);
        assertThat(plan.currentValues()).containsEntry("openingBalance", TestFixtures.validValues().get("openingBalance"));
        assertThat(plan.currentValues()).containsKey("transactions");
        assertThat(plan.issues()).isEqualTo(report.blocking());
        assertThat(plan.issues()).noneMatch(issue -> issue.severity() == Severity.WARNING);
    }

    @Test
    void schemaIssuesOnSameTopLevelFieldAreDeduplicated() {
        List<BusinessRule> rules = List.of();
        VerificationReport report = new VerificationReport(List.of(
                new Issue("MISSING_FIELD", Severity.BLOCKING, "SCHEMA", List.of("bankName"), "missing", null, null),
                new Issue("INVALID_STRING", Severity.BLOCKING, "SCHEMA", List.of("bankName"), "invalid", null, null)));

        Optional<RepairRequest> plan = new TargetedRepairPolicy(rules).plan(context(report, 1, 2, rules));

        assertThat(plan).isPresent();
        assertThat(plan.orElseThrow().targetPaths()).containsExactly("bankName");
        assertThat(plan.orElseThrow().attempt()).isEqualTo(2);
    }

    @Test
    void returnsEmptyWhenNoBlockingIssuesOrAttemptsExhausted() {
        List<BusinessRule> rules = List.of(TestFixtures.closingBalanceRule("CLOSING_BALANCE", List.of("closingBalance")));
        VerificationReport warningOnly = new VerificationReport(List.of(
                new Issue("UNKNOWN_FIELD", Severity.WARNING, "SCHEMA", List.of("extra"), "warning", null, null)));
        VerificationReport blocking = new VerificationReport(List.of(
                new Issue("CLOSING_BALANCE_MISMATCH", Severity.BLOCKING, "CLOSING_BALANCE", List.of("closingBalance"), "bad", null, null)));
        TargetedRepairPolicy policy = new TargetedRepairPolicy(rules);

        assertThat(policy.plan(context(VerificationReport.empty(), 0, 2, rules))).isEmpty();
        assertThat(policy.plan(context(warningOnly, 0, 2, rules))).isEmpty();
        assertThat(policy.plan(context(blocking, 2, 2, rules))).isEmpty();
    }

    @Test
    void returnsEmptyWhenAnyBlockingIssueHasNoSafeTarget() {
        VerificationReport unknownRule = new VerificationReport(List.of(
                new Issue("RULE_X", Severity.BLOCKING, "NO_SUCH_RULE", List.of("closingBalance"), "bad", null, null)));
        assertThat(new TargetedRepairPolicy(List.of()).plan(context(unknownRule, 0, 2, List.of()))).isEmpty();

        List<BusinessRule> noTargetRules = List.of(TestFixtures.closingBalanceRule("CLOSING_BALANCE", List.of()));
        VerificationReport noTarget = new VerificationReport(List.of(
                new Issue("CLOSING_BALANCE_MISMATCH", Severity.BLOCKING, "CLOSING_BALANCE", List.of("closingBalance"), "bad", null, null)));
        assertThat(new TargetedRepairPolicy(noTargetRules).plan(context(noTarget, 0, 2, noTargetRules))).isEmpty();

        VerificationReport unknownField = new VerificationReport(List.of(
                new Issue("INVALID_DECIMAL", Severity.BLOCKING, "SCHEMA", List.of("unknown.field"), "bad", null, null)));
        assertThat(new TargetedRepairPolicy(List.of()).plan(context(unknownField, 0, 2, List.of()))).isEmpty();

        List<BusinessRule> nestedTargetRules = List.of(new TestFixtures.SimpleRule(
                "NESTED", TestFixtures.SCHEMA_VERSION, List.of("transactions[0].amount"), "NESTED", List.of("transactions")));
        VerificationReport nestedTarget = new VerificationReport(List.of(
                new Issue("NESTED", Severity.BLOCKING, "NESTED", List.of("transactions"), "bad", null, null)));
        assertThat(new TargetedRepairPolicy(nestedTargetRules).plan(context(nestedTarget, 0, 2, nestedTargetRules))).isEmpty();
    }

    @Test
    void anonymousRuleWithNullTargetsIsTreatedAsUnsafe() {
        BusinessRule nullTargetRule = new BusinessRule() {
            @Override
            public String id() {
                return "NULL_TARGET";
            }

            @Override
            public String schemaId() {
                return TestFixtures.SCHEMA_ID;
            }

            @Override
            public String schemaVersion() {
                return TestFixtures.SCHEMA_VERSION;
            }

            @Override
            public List<Issue> check(io.github.only1nn.fieldloop.core.spi.RuleContext context) {
                return List.of();
            }

            @Override
            public List<String> repairTargets() {
                return null;
            }
        };
        VerificationReport report = new VerificationReport(List.of(
                new Issue("RULE_X", Severity.BLOCKING, "NULL_TARGET", List.of("closingBalance"), "bad", null, null)));
        List<BusinessRule> rules = List.of(nullTargetRule);

        assertThat(new TargetedRepairPolicy(rules).plan(context(report, 0, 2, rules))).isEmpty();
    }

    private List<Issue> concat(List<Issue> first, Issue extra) {
        java.util.ArrayList<Issue> all = new java.util.ArrayList<>(first);
        all.add(extra);
        return all;
    }
}
