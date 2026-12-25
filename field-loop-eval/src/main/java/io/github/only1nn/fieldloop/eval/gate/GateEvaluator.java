package io.github.only1nn.fieldloop.eval.gate;

import io.github.only1nn.fieldloop.eval.report.EvalReport;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * 描述：按 GateConfig 计算硬约束、质量下限与基线回退检查，得到可解释的 GateResult。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class GateEvaluator {

    /**
     * 描述：评估全部门禁项；effectiveMaxRepairAttempts 为本次运行实际生效的最大修复轮次。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public GateResult evaluate(EvalReport.Metrics metrics, int effectiveMaxRepairAttempts, GateConfig gate) {
        Objects.requireNonNull(metrics, "metrics");
        Objects.requireNonNull(gate, "gate");
        List<GateCheck> checks = new ArrayList<>();
        checks.add(new GateCheck("blockingEscape", metrics.blockingEscaped() == 0 && metrics.blockingEscapeRate() <= gate.maxBlockingEscapeRate(),
                "escaped=0 且 rate≤" + fmt(gate.maxBlockingEscapeRate()),
                "escaped=" + metrics.blockingEscaped() + ", rate=" + fmt(metrics.blockingEscapeRate()),
                "PASS/REPAIRED 样本必须全部通过确定性重校验"));
        checks.add(new GateCheck("repairAttemptBound", effectiveMaxRepairAttempts <= gate.maxRepairAttempts(),
                "effectiveMaxRepairAttempts≤" + gate.maxRepairAttempts(),
                "effectiveMaxRepairAttempts=" + effectiveMaxRepairAttempts,
                "修复轮次不得超过门禁上限"));
        checks.add(new GateCheck("issueLabelMismatch", metrics.issueLabelMismatches() <= gate.maxIssueLabelMismatches(),
                "mismatches≤" + gate.maxIssueLabelMismatches(),
                "mismatches=" + metrics.issueLabelMismatches(),
                "首轮 blocking 标签集合须与 gold 一致"));
        checks.add(atLeast("finalMicroF1", metrics.finalMicro().f1(), gate.minFinalMicroF1(), "最终字段级 micro F1"));
        checks.add(atLeast("finalMacroF1", metrics.finalMacroF1(), gate.minFinalMacroF1(), "最终字段级 macro F1"));
        checks.add(atLeast("exactMatchRate", metrics.exactMatchRate(), gate.minExactMatchRate(), "最终整单精确匹配率"));
        checks.add(atLeast("repairSuccessRate", metrics.repairSuccessRate(), gate.minRepairSuccessRate(), "修复成功率"));
        GateConfig.Baseline baseline = gate.baseline();
        if (baseline.finalMicroF1() != null) {
            double floor = baseline.finalMicroF1() - gate.maxF1Drop();
            checks.add(atLeast("baselineMicroF1", metrics.finalMicro().f1(), floor,
                    "最终 micro F1 不低于基线 " + fmt(baseline.finalMicroF1()) + " - " + fmt(gate.maxF1Drop())));
        }
        if (baseline.finalMacroF1() != null) {
            double floor = baseline.finalMacroF1() - gate.maxF1Drop();
            checks.add(atLeast("baselineMacroF1", metrics.finalMacroF1(), floor,
                    "最终 macro F1 不低于基线 " + fmt(baseline.finalMacroF1()) + " - " + fmt(gate.maxF1Drop())));
        }
        if (baseline.exactMatchRate() != null) {
            double floor = baseline.exactMatchRate() - gate.maxExactMatchDrop();
            checks.add(atLeast("baselineExactMatch", metrics.exactMatchRate(), floor,
                    "exactMatchRate 不低于基线 " + fmt(baseline.exactMatchRate()) + " - " + fmt(gate.maxExactMatchDrop())));
        }
        return GateResult.of(checks);
    }

    private GateCheck atLeast(String id, double actual, double target, String message) {
        return new GateCheck(id, actual >= target, "≥" + fmt(target), fmt(actual), message);
    }

    private String fmt(double value) {
        return String.format(Locale.ROOT, "%.4f", value);
    }
}
