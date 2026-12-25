package io.github.only1nn.fieldloop.eval;

import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.model.FieldDefinition;
import io.github.only1nn.fieldloop.core.model.Issue;
import io.github.only1nn.fieldloop.core.model.Severity;
import io.github.only1nn.fieldloop.core.spi.BusinessRule;
import io.github.only1nn.fieldloop.core.spi.RuleContext;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 描述：eval 测试夹具：小型发票 Schema、金额合计规则与两文档合成数据集（doc-a 正确、doc-b 首轮金额错）。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
final class EvalFixtures {

    static final String SCHEMA_ID = "demo.invoice";
    static final String SCHEMA_VERSION = "v1";

    private EvalFixtures() {
    }

    static ExtractionSchema schema() {
        FieldDefinition items = FieldDefinition.list("items", true, "明细行", List.of(
                FieldDefinition.string("label", true, "标签"),
                FieldDefinition.decimal("value", true, "金额", 2)));
        return new ExtractionSchema(SCHEMA_ID, SCHEMA_VERSION, "{}",
                List.of(FieldDefinition.string("name", true, "名称"),
                        FieldDefinition.decimal("amount", true, "总额", 2),
                        items));
    }

    /**
     * 描述：总额必须等于明细行 value 之和；repairable=false 时不提供修复目标，用于产生 NEEDS_REVIEW。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    static final class InvoiceTotalRule implements BusinessRule {

        private final boolean repairable;

        InvoiceTotalRule(boolean repairable) {
            this.repairable = repairable;
        }

        @Override
        public String id() {
            return "TOTAL_RULE";
        }

        @Override
        public String schemaId() {
            return SCHEMA_ID;
        }

        @Override
        public String schemaVersion() {
            return SCHEMA_VERSION;
        }

        @Override
        public List<Issue> check(RuleContext context) {
            Object amountValue = context.value("amount");
            Object itemsValue = context.value("items");
            if (!(amountValue instanceof BigDecimal amount) || !(itemsValue instanceof List<?> items)) {
                return List.of(new Issue("TOTAL_UNCHECKABLE", Severity.BLOCKING, id(),
                        List.of("amount", "items"), "amount/items 不可校验", null, amountValue));
            }
            BigDecimal sum = BigDecimal.ZERO;
            for (Object item : items) {
                if (!(item instanceof Map<?, ?> map) || !(map.get("value") instanceof BigDecimal value)) {
                    return List.of(new Issue("TOTAL_UNCHECKABLE", Severity.BLOCKING, id(),
                            List.of("amount", "items"), "明细行 value 不可校验", null, null));
                }
                sum = sum.add(value);
            }
            if (amount.compareTo(sum) == 0) {
                return List.of();
            }
            return List.of(new Issue("TOTAL_MISMATCH", Severity.BLOCKING, id(), List.of("amount", "items"),
                    "amount 不等于 items.value 之和", sum, amount));
        }

        @Override
        public List<String> repairTargets() {
            return repairable ? List.of("amount", "items") : List.of();
        }
    }

    /**
     * 描述：写入合成数据集；doc-b 的修复信封由参数控制（空数组用于 NEEDS_REVIEW 场景）。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    static Path writeDataset(Path root, String repairsForB) throws IOException {
        Files.createDirectories(root.resolve("documents"));
        Files.writeString(root.resolve("manifest.json"), """
                {
                  "datasetId": "demo-invoice-v1",
                  "schemaId": "demo.invoice",
                  "schemaVersion": "v1",
                  "description": "eval 测试合成数据"
                }
                """, StandardCharsets.UTF_8);
        Files.writeString(root.resolve("gold.jsonl"), """
                {"documentId":"doc-a","category":"clean","fields":{"name":"Alice","amount":30.00,"items":[{"label":"a","value":10},{"label":"b","value":20}]},"expectedInitialBlockingIssues":[]}
                {"documentId":"doc-b","category":"repair","fields":{"name":"Bob","amount":15.00,"items":[{"label":"x","value":5},{"label":"y","value":10}]},"expectedInitialBlockingIssues":[{"ruleId":"TOTAL_RULE","code":"TOTAL_MISMATCH","fieldPaths":["items","amount"]}]}
                """, StandardCharsets.UTF_8);
        Files.writeString(root.resolve("fixtures.json"), """
                {
                  "doc-a": {
                    "extract": {"fields": {
                      "name": {"value": "Alice"},
                      "amount": {"value": 30.00},
                      "items": {"value": [{"label": "a", "value": 10}, {"label": "b", "value": 20}]}
                    }},
                    "repairs": []
                  },
                  "doc-b": {
                    "extract": {"fields": {
                      "name": {"value": "Bob"},
                      "amount": {"value": 99.00},
                      "items": {"value": [{"label": "x", "value": 5}, {"label": "y", "value": 10}]}
                    }},
                    "repairs": %s
                  }
                }
                """.replace("%s", repairsForB), StandardCharsets.UTF_8);
        Files.writeString(root.resolve("documents/doc-a.txt"), "合成发票 A：Alice，合计 30.00\n", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("documents/doc-b.txt"), "合成发票 B：Bob，合计 15.00\n", StandardCharsets.UTF_8);
        return root;
    }

    static String repairedB() {
        return """
                [
                  {"fields": {
                    "amount": {"value": "15.00"}
                  }}
                ]
                """;
    }
}
