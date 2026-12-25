package io.github.only1nn.fieldloop.eval.gate;

import tools.jackson.databind.JsonNode;

import java.util.Objects;

/**
 * 描述：评测门禁配置：最终质量下限、修复成功/逃逸硬约束、与基线的回退下限。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record GateConfig(
        double minFinalMicroF1,
        double minFinalMacroF1,
        double minExactMatchRate,
        double minRepairSuccessRate,
        double maxBlockingEscapeRate,
        int maxRepairAttempts,
        int maxIssueLabelMismatches,
        Baseline baseline,
        double maxF1Drop,
        double maxExactMatchDrop) {

    /**
     * 描述：基线指标快照；字段可为 null，表示该项不做基线回退检查。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public record Baseline(Double finalMicroF1, Double finalMacroF1, Double exactMatchRate) {
    }

    public GateConfig {
        requireRate(minFinalMicroF1, "minFinalMicroF1");
        requireRate(minFinalMacroF1, "minFinalMacroF1");
        requireRate(minExactMatchRate, "minExactMatchRate");
        requireRate(minRepairSuccessRate, "minRepairSuccessRate");
        requireRate(maxBlockingEscapeRate, "maxBlockingEscapeRate");
        if (maxRepairAttempts < 0) {
            throw new IllegalArgumentException("maxRepairAttempts 不能为负数");
        }
        if (maxIssueLabelMismatches < 0) {
            throw new IllegalArgumentException("maxIssueLabelMismatches 不能为负数");
        }
        if (maxF1Drop < 0 || maxExactMatchDrop < 0) {
            throw new IllegalArgumentException("回退容忍度不能为负数");
        }
        baseline = Objects.requireNonNull(baseline, "baseline");
        if (baseline.finalMicroF1() != null) {
            requireRate(baseline.finalMicroF1(), "baseline.finalMicroF1");
        }
        if (baseline.finalMacroF1() != null) {
            requireRate(baseline.finalMacroF1(), "baseline.finalMacroF1");
        }
        if (baseline.exactMatchRate() != null) {
            requireRate(baseline.exactMatchRate(), "baseline.exactMatchRate");
        }
    }

    /**
     * 描述：默认门禁：最终微/宏 F1≥0.95、exact≥0.90、修复成功率≥0.50、逃逸≤0、最多 2 轮、标签失配≤0、微 F1 较基线 1.0 回退不超过 0.02、exact 回退不超过 0.05。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public static GateConfig defaults() {
        return new GateConfig(0.95, 0.95, 0.90, 0.50, 0.0, 2, 0,
                new Baseline(1.0, null, 1.0), 0.02, 0.05);
    }

    /**
     * 描述：从 JSON 对象解析门禁配置；缺省字段使用默认值，baseline 节点存在时只覆盖其中出现的项（其余不做基线检查）。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public static GateConfig fromJson(JsonNode node) {
        if (node == null || !node.isObject()) {
            throw new IllegalArgumentException("门禁配置必须是 JSON 对象");
        }
        GateConfig defaults = defaults();
        Baseline baseline = defaults.baseline();
        JsonNode baselineNode = node.get("baseline");
        if (baselineNode != null && !baselineNode.isNull()) {
            if (!baselineNode.isObject()) {
                throw new IllegalArgumentException("gate.baseline 必须是对象");
            }
            baseline = new Baseline(
                    optionalNumber(baselineNode, "finalMicroF1"),
                    optionalNumber(baselineNode, "finalMacroF1"),
                    optionalNumber(baselineNode, "exactMatchRate"));
        }
        return new GateConfig(
                number(node, "minFinalMicroF1", defaults.minFinalMicroF1()),
                number(node, "minFinalMacroF1", defaults.minFinalMacroF1()),
                number(node, "minExactMatchRate", defaults.minExactMatchRate()),
                number(node, "minRepairSuccessRate", defaults.minRepairSuccessRate()),
                number(node, "maxBlockingEscapeRate", defaults.maxBlockingEscapeRate()),
                integer(node, "maxRepairAttempts", defaults.maxRepairAttempts()),
                integer(node, "maxIssueLabelMismatches", defaults.maxIssueLabelMismatches()),
                baseline,
                number(node, "maxF1Drop", defaults.maxF1Drop()),
                number(node, "maxExactMatchDrop", defaults.maxExactMatchDrop()));
    }

    private static void requireRate(double value, String name) {
        if (Double.isNaN(value) || value < 0.0 || value > 1.0) {
            throw new IllegalArgumentException(name + " 必须在 [0,1] 内");
        }
    }

    private static double number(JsonNode node, String field, double fallback) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return fallback;
        }
        if (!value.isNumber()) {
            throw new IllegalArgumentException("gate." + field + " 必须是数字");
        }
        return value.doubleValue();
    }

    private static int integer(JsonNode node, String field, int fallback) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return fallback;
        }
        if (!value.isIntegralNumber()) {
            throw new IllegalArgumentException("gate." + field + " 必须是整数");
        }
        return value.intValue();
    }

    private static Double optionalNumber(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isNumber()) {
            throw new IllegalArgumentException("gate.baseline." + field + " 必须是数字");
        }
        return value.doubleValue();
    }
}
