package io.github.only1nn.fieldloop.web.bank;

import io.github.only1nn.fieldloop.core.model.Issue;
import io.github.only1nn.fieldloop.core.model.Severity;
import io.github.only1nn.fieldloop.core.spi.BusinessRule;
import io.github.only1nn.fieldloop.core.spi.RuleContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 描述：银行对账单确定性业务规则集合：期末余额汇总、逐笔余额、交易日期范围与顺序；规则只读且不调用模型。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class BankStatementRules {

    private BankStatementRules() {
    }

    public static List<BusinessRule> all() {
        return List.of(new ClosingBalanceRule(), new RunningBalanceRule(), new TransactionDateRule());
    }

    /**
     * 描述：汇总规则：期初余额 + 全部交易金额之和 应等于期末余额。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public static final class ClosingBalanceRule implements BusinessRule {

        public static final String RULE_ID = "R-SUM-001";
        public static final String CODE = "CLOSING_BALANCE_MISMATCH";

        @Override
        public String id() {
            return RULE_ID;
        }

        @Override
        public String schemaId() {
            return BankStatementSchema.SCHEMA_ID;
        }

        @Override
        public String schemaVersion() {
            return BankStatementSchema.SCHEMA_VERSION;
        }

        @Override
        public List<Issue> check(RuleContext context) {
            Object opening = context.value("openingBalance");
            Object closing = context.value("closingBalance");
            Object transactionsValue = context.value("transactions");
            if (!(opening instanceof BigDecimal openingValue) || !(closing instanceof BigDecimal closingValue)) {
                return List.of();
            }
            if (!(transactionsValue instanceof List<?>)) {
                return List.of();
            }
            BigDecimal sum = openingValue;
            for (Map<String, Object> item : transactionItems(transactionsValue)) {
                Object amount = item == null ? null : item.get("amount");
                if (!(amount instanceof BigDecimal amountValue)) {
                    return List.of();
                }
                sum = sum.add(amountValue);
            }
            if (sum.compareTo(closingValue) != 0) {
                return List.of(new Issue(CODE, Severity.BLOCKING, RULE_ID,
                        List.of("openingBalance", "transactions", "closingBalance"),
                        "期初余额加全部交易金额之和应等于期末余额",
                        sum.stripTrailingZeros().toPlainString(),
                        closingValue.stripTrailingZeros().toPlainString()));
            }
            return List.of();
        }

        @Override
        public List<String> repairTargets() {
            // 不改动期初余额：让模型重抽交易明细与期末余额，避免把差异直接抹平。
            return List.of("transactions", "closingBalance");
        }
    }

    /**
     * 描述：逐笔余额规则：每笔交易后的余额应等于期初余额加上截至本笔的累计金额。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public static final class RunningBalanceRule implements BusinessRule {

        public static final String RULE_ID = "R-LINE-001";
        public static final String CODE = "RUNNING_BALANCE_MISMATCH";

        @Override
        public String id() {
            return RULE_ID;
        }

        @Override
        public String schemaId() {
            return BankStatementSchema.SCHEMA_ID;
        }

        @Override
        public String schemaVersion() {
            return BankStatementSchema.SCHEMA_VERSION;
        }

        @Override
        public List<Issue> check(RuleContext context) {
            Object opening = context.value("openingBalance");
            if (!(opening instanceof BigDecimal running)) {
                return List.of();
            }
            Object transactionsValue = context.value("transactions");
            if (!(transactionsValue instanceof List<?>)) {
                return List.of();
            }
            List<Map<String, Object>> items = transactionItems(transactionsValue);
            List<Issue> issues = new ArrayList<>();
            for (int i = 0; i < items.size(); i++) {
                Map<String, Object> item = items.get(i);
                Object amount = item == null ? null : item.get("amount");
                Object balance = item == null ? null : item.get("balance");
                if (!(amount instanceof BigDecimal amountValue) || !(balance instanceof BigDecimal balanceValue)) {
                    return List.of();
                }
                running = running.add(amountValue);
                if (running.compareTo(balanceValue) != 0) {
                    issues.add(new Issue(CODE, Severity.BLOCKING, RULE_ID,
                            List.of("transactions[" + i + "].balance"),
                            "第 " + (i + 1) + " 笔交易后的余额与期初余额加累计交易金额不一致",
                            running.stripTrailingZeros().toPlainString(),
                            balanceValue.stripTrailingZeros().toPlainString()));
                }
            }
            return issues;
        }

        @Override
        public List<String> repairTargets() {
            return List.of("transactions");
        }
    }

    /**
     * 描述：日期规则：交易日期应落在对账期间内，且按非递减顺序排列。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public static final class TransactionDateRule implements BusinessRule {

        public static final String RULE_ID = "R-DATE-001";
        public static final String OUT_OF_RANGE = "TRANSACTION_DATE_OUT_OF_RANGE";
        public static final String ORDER_INVALID = "TRANSACTION_DATE_ORDER_INVALID";

        @Override
        public String id() {
            return RULE_ID;
        }

        @Override
        public String schemaId() {
            return BankStatementSchema.SCHEMA_ID;
        }

        @Override
        public String schemaVersion() {
            return BankStatementSchema.SCHEMA_VERSION;
        }

        @Override
        public List<Issue> check(RuleContext context) {
            Object startValue = context.value("periodStart");
            Object endValue = context.value("periodEnd");
            if (!(startValue instanceof LocalDate start) || !(endValue instanceof LocalDate end)) {
                return List.of();
            }
            Object transactionsValue = context.value("transactions");
            if (!(transactionsValue instanceof List<?>)) {
                return List.of();
            }
            List<Issue> issues = new ArrayList<>();
            LocalDate previous = null;
            List<Map<String, Object>> items = transactionItems(transactionsValue);
            for (int i = 0; i < items.size(); i++) {
                Map<String, Object> item = items.get(i);
                Object dateValue = item == null ? null : item.get("date");
                if (!(dateValue instanceof LocalDate date)) {
                    return List.of();
                }
                String path = "transactions[" + i + "].date";
                if (date.isBefore(start) || date.isAfter(end)) {
                    issues.add(new Issue(OUT_OF_RANGE, Severity.BLOCKING, RULE_ID, List.of(path),
                            "第 " + (i + 1) + " 笔交易日期不在对账期间内",
                            start + " 至 " + end, date.toString()));
                }
                if (previous != null && date.isBefore(previous)) {
                    issues.add(new Issue(ORDER_INVALID, Severity.BLOCKING, RULE_ID, List.of(path),
                            "第 " + (i + 1) + " 笔交易日期早于上一笔",
                            ">=" + previous, date.toString()));
                }
                previous = date;
            }
            return issues;
        }

        @Override
        public List<String> repairTargets() {
            return List.of("transactions");
        }
    }

    /**
     * 描述：把 transactions 规范化值安全转换为行 Map 列表；类型不符的行以 null 占位，由 Schema 校验负责报错。
     */
    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> transactionItems(Object transactions) {
        if (!(transactions instanceof List<?> list)) {
            return List.of();
        }
        List<Map<String, Object>> result = new ArrayList<>(list.size());
        for (Object item : list) {
            result.add(item instanceof Map<?, ?> ? (Map<String, Object>) item : null);
        }
        return result;
    }
}
