package io.github.only1nn.fieldloop.core.engine;

import io.github.only1nn.fieldloop.core.model.DocumentInput;
import io.github.only1nn.fieldloop.core.model.ExtractedField;
import io.github.only1nn.fieldloop.core.model.ExtractionOutput;
import io.github.only1nn.fieldloop.core.model.ExtractionRequest;
import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.model.FieldDefinition;
import io.github.only1nn.fieldloop.core.model.Issue;
import io.github.only1nn.fieldloop.core.model.RepairRequest;
import io.github.only1nn.fieldloop.core.model.Severity;
import io.github.only1nn.fieldloop.core.model.Usage;
import io.github.only1nn.fieldloop.core.spi.BusinessRule;
import io.github.only1nn.fieldloop.core.spi.Repairer;
import io.github.only1nn.fieldloop.core.spi.RuleContext;
import io.github.only1nn.fieldloop.core.spi.StructuredExtractor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

final class TestFixtures {

    static final String SCHEMA_ID = "bank_statement";
    static final String SCHEMA_VERSION = "1.0";

    private TestFixtures() {
    }

    static ExtractionSchema schema() {
        return new ExtractionSchema(SCHEMA_ID, SCHEMA_VERSION, "{\"type\":\"object\"}", List.of(
                FieldDefinition.string("bankName", true, "银行名称"),
                FieldDefinition.string("accountNo", true, "账号"),
                FieldDefinition.string("customerName", true, "户名"),
                FieldDefinition.date("statementPeriodStart", true, "开始日期"),
                FieldDefinition.date("statementPeriodEnd", true, "结束日期"),
                FieldDefinition.enumString("currency", true, "币种", List.of("CNY", "USD")),
                FieldDefinition.decimal("openingBalance", true, "期初余额", 2),
                FieldDefinition.decimal("closingBalance", true, "期末余额", 2),
                FieldDefinition.list("transactions", true, "交易明细", List.of(
                        FieldDefinition.date("date", true, "交易日"),
                        FieldDefinition.string("description", true, "摘要"),
                        FieldDefinition.decimal("amount", true, "金额", 2),
                        FieldDefinition.decimal("balance", true, "余额", 2)))));
    }

    static DocumentInput doc() {
        return new DocumentInput("doc-001", "statement.txt", "text/plain", "示例银行对账单，合成数据，仅用于测试。");
    }

    static Map<String, Object> validValues() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("bankName", "示例银行");
        values.put("accountNo", "6222000011112222");
        values.put("customerName", "张三");
        values.put("statementPeriodStart", LocalDate.of(2026, 1, 1));
        values.put("statementPeriodEnd", LocalDate.of(2026, 1, 31));
        values.put("currency", "CNY");
        values.put("openingBalance", new BigDecimal("1000.00"));
        values.put("closingBalance", new BigDecimal("1400.00"));
        values.put("transactions", new ArrayList<>(List.of(
                transaction("2026-01-05", "工资", "500.00", "1500.00"),
                transaction("2026-01-10", "消费", "-100.00", "1400.00"))));
        return values;
    }

    static Map<String, Object> transaction(String date, String description, String amount, String balance) {
        Map<String, Object> transaction = new LinkedHashMap<>();
        transaction.put("date", LocalDate.parse(date));
        transaction.put("description", description);
        transaction.put("amount", new BigDecimal(amount));
        transaction.put("balance", new BigDecimal(balance));
        return transaction;
    }

    static ExtractionOutput outputOf(Map<String, Object> values) {
        List<ExtractedField> fields = new ArrayList<>();
        for (FieldDefinition definition : schema().fields()) {
            fields.add(field(definition.path(), values.get(definition.path())));
        }
        return new ExtractionOutput(SCHEMA_ID, SCHEMA_VERSION, fields, Usage.of(100, 20), 10L, "scripted", "fake-model");
    }

    static ExtractionOutput validOutput() {
        return outputOf(validValues());
    }

    static ExtractionOutput output(Object... pathValuePairs) {
        if (pathValuePairs.length % 2 != 0) {
            throw new IllegalArgumentException("字段路径与值必须成对出现");
        }
        List<ExtractedField> fields = new ArrayList<>();
        for (int i = 0; i < pathValuePairs.length; i += 2) {
            fields.add(field((String) pathValuePairs[i], pathValuePairs[i + 1]));
        }
        return new ExtractionOutput(SCHEMA_ID, SCHEMA_VERSION, fields, Usage.of(100, 20), 10L, "scripted", "fake-model");
    }

    static ExtractedField field(String path, Object value) {
        return new ExtractedField(path, value, null, "p:" + path, 0.9d);
    }

    static BusinessRule closingBalanceRule(String id, List<String> repairTargets) {
        return new ClosingBalanceRule(id, SCHEMA_VERSION, repairTargets);
    }

    static ExtractionPipeline pipeline(StructuredExtractor extractor, List<BusinessRule> rules, int maxRepairAttempts) {
        VerificationEngine verifier = new VerificationEngine(rules);
        Repairer repairer = new TargetedRepairPolicy(rules);
        return new ExtractionPipeline(extractor, verifier, repairer, maxRepairAttempts);
    }

    /**
     * 描述：测试用跨字段规则：期末余额 = 期初余额 + 全部交易金额合计。
     */
    static final class ClosingBalanceRule implements BusinessRule {
        private final String id;
        private final String schemaVersion;
        private final List<String> repairTargets;

        ClosingBalanceRule(String id, String schemaVersion, List<String> repairTargets) {
            this.id = id;
            this.schemaVersion = schemaVersion;
            this.repairTargets = List.copyOf(repairTargets);
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String schemaId() {
            return SCHEMA_ID;
        }

        @Override
        public String schemaVersion() {
            return schemaVersion;
        }

        @Override
        public List<String> repairTargets() {
            return repairTargets;
        }

        @Override
        public List<Issue> check(RuleContext context) {
            Object opening = context.value("openingBalance");
            Object closing = context.value("closingBalance");
            Object transactions = context.value("transactions");
            if (!(opening instanceof BigDecimal openingDecimal)
                    || !(closing instanceof BigDecimal closingDecimal)
                    || !(transactions instanceof List<?> list)) {
                return List.of();
            }
            BigDecimal expected = openingDecimal;
            for (Object item : list) {
                if (!(item instanceof Map<?, ?> map) || !(map.get("amount") instanceof BigDecimal amount)) {
                    return List.of();
                }
                expected = expected.add(amount);
            }
            if (closingDecimal.compareTo(expected) == 0) {
                return List.of();
            }
            return List.of(new Issue(
                    "CLOSING_BALANCE_MISMATCH",
                    Severity.BLOCKING,
                    id,
                    List.of("closingBalance", "transactions"),
                    "期末余额应等于期初余额加交易金额合计",
                    expected.toPlainString(),
                    closingDecimal.toPlainString()));
        }
    }

    static final class SimpleRule implements BusinessRule {
        private final String id;
        private final String schemaVersion;
        private final List<String> repairTargets;
        private final String code;
        private final List<String> paths;

        SimpleRule(String id, String schemaVersion, List<String> repairTargets, String code, List<String> paths) {
            this.id = id;
            this.schemaVersion = schemaVersion;
            this.repairTargets = List.copyOf(repairTargets);
            this.code = code;
            this.paths = List.copyOf(paths);
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String schemaId() {
            return SCHEMA_ID;
        }

        @Override
        public String schemaVersion() {
            return schemaVersion;
        }

        @Override
        public List<String> repairTargets() {
            return repairTargets;
        }

        @Override
        public List<Issue> check(RuleContext context) {
            return List.of(new Issue(code, Severity.BLOCKING, id, paths, "rule failed", "ok", "bad"));
        }
    }

    static final class ScriptedExtractor implements StructuredExtractor {
        private final Deque<Supplier<ExtractionOutput>> extractQueue = new ArrayDeque<>();
        private final Deque<Function<RepairRequest, ExtractionOutput>> repairQueue = new ArrayDeque<>();
        int extractCalls;
        final List<RepairRequest> repairRequests = new ArrayList<>();

        ScriptedExtractor onExtract(Supplier<ExtractionOutput> supplier) {
            extractQueue.add(supplier);
            return this;
        }

        ScriptedExtractor onRepair(Function<RepairRequest, ExtractionOutput> function) {
            repairQueue.add(function);
            return this;
        }

        @Override
        public ExtractionOutput extract(ExtractionRequest request) {
            extractCalls++;
            Supplier<ExtractionOutput> supplier = extractQueue.poll();
            if (supplier == null) {
                throw new IllegalStateException("unexpected extract call");
            }
            return supplier.get();
        }

        @Override
        public ExtractionOutput repair(RepairRequest request) {
            repairRequests.add(request);
            Function<RepairRequest, ExtractionOutput> function = repairQueue.poll();
            if (function == null) {
                throw new IllegalStateException("unexpected repair call");
            }
            return function.apply(request);
        }
    }
}
