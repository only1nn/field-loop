package io.github.only1nn.fieldloop.eval.report;

import io.github.only1nn.fieldloop.eval.gate.GateCheck;

import java.util.List;
import java.util.Locale;

/**
 * 描述：把 EvalReport 渲染为便于评审的 Markdown：元信息、门禁、指标、逐字段表与失败/非精确样本明细。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class ReportRenderer {

    private ReportRenderer() {
    }

    /**
     * 描述：生成 Markdown 报告文本。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public static String toMarkdown(EvalReport report) {
        EvalReport.Metrics m = report.metrics();
        StringBuilder sb = new StringBuilder();
        sb.append("# field-loop 评测报告\n\n");
        sb.append("- 数据集：`").append(report.datasetId()).append("`\n");
        sb.append("- Schema：`").append(report.schemaId()).append("@").append(report.schemaVersion()).append("`\n");
        sb.append("- 抽取器：`").append(report.extractor()).append("`\n");
        sb.append("- 模型：`").append(report.model()).append("`\n");
        sb.append("- 门禁：**").append(report.gate().passed() ? "PASS" : "FAIL").append("**\n");
        sb.append("- 样本数：").append(report.documents().size()).append("\n\n");

        sb.append("## 汇总指标\n\n");
        sb.append("| 指标 | 首轮 | 最终 |\n|---|---:|---:|\n");
        sb.append("| micro Precision | ").append(pct(m.initialMicro().precision())).append(" | ").append(pct(m.finalMicro().precision())).append(" |\n");
        sb.append("| micro Recall | ").append(pct(m.initialMicro().recall())).append(" | ").append(pct(m.finalMicro().recall())).append(" |\n");
        sb.append("| micro F1 | ").append(fmt(m.initialMicro().f1())).append(" | ").append(fmt(m.finalMicro().f1())).append(" |\n");
        sb.append("| macro F1 | ").append(fmt(m.initialMacroF1())).append(" | ").append(fmt(m.finalMacroF1())).append(" |\n");
        sb.append("| TP / FP / FN | ")
                .append(m.initialMicro().tp()).append(" / ").append(m.initialMicro().fp()).append(" / ").append(m.initialMicro().fn())
                .append(" | ")
                .append(m.finalMicro().tp()).append(" / ").append(m.finalMicro().fp()).append(" / ").append(m.finalMicro().fn())
                .append(" |\n\n");

        sb.append("| 指标 | 值 |\n|---|---:|\n");
        sb.append("| exactMatchRate（整单精确匹配率） | ").append(pct(m.exactMatchRate())).append(" |\n");
        sb.append("| passRate（PASS/REPAIRED） | ").append(pct(m.passRate())).append(" |\n");
        sb.append("| repairSuccessRate（修复成功率） | ").append(pct(m.repairSuccessRate()))
                .append("（").append(m.repairSucceeded()).append("/").append(m.repairEntered()).append("）|\n");
        sb.append("| blockingEscape（逃逸） | ").append(m.blockingEscaped()).append("（").append(pct(m.blockingEscapeRate())).append("）|\n");
        sb.append("| averageRepairAttempts（进入修复样本平均轮次） | ").append(fmt(m.averageRepairAttempts())).append(" |\n");
        sb.append("| maxRepairAttemptsUsed | ").append(m.maxRepairAttemptsUsed()).append(" |\n");
        sb.append("| tokens（in / out / total） | ").append(m.totalInputTokens()).append(" / ")
                .append(m.totalOutputTokens()).append(" / ").append(m.totalTokens()).append(" |\n");
        sb.append("| latencyMs（total / avg） | ").append(m.totalLatencyMs()).append(" / ").append(fmt(m.averageLatencyMs())).append(" |\n");
        sb.append("| issueLabelMismatches | ").append(m.issueLabelMismatches()).append(" |\n\n");

        sb.append("## 门禁检查\n\n");
        sb.append("| 检查项 | 结果 | 目标 | 实际 | 说明 |\n|---|---|---|---|---|\n");
        for (GateCheck check : report.gate().checks()) {
            sb.append("| ").append(escape(check.id())).append(" | ").append(check.passed() ? "PASS" : "FAIL")
                    .append(" | ").append(escape(check.target())).append(" | ").append(escape(check.actual()))
                    .append(" | ").append(escape(check.message())).append(" |\n");
        }
        sb.append('\n');

        sb.append("## 最终逐字段指标\n\n");
        appendFieldTable(sb, report.fieldMetricsFinal());
        sb.append("## 首轮逐字段指标\n\n");
        appendFieldTable(sb, report.fieldMetricsInitial());

        sb.append("## 样本明细\n\n");
        sb.append("| 文档 | 分类 | 状态 | 通过 | 精确匹配 | 修复轮次 | 逃逸 | 标签一致 |\n|---|---|---|---|---|---:|---|---|\n");
        for (DocumentReport document : report.documents()) {
            sb.append("| ").append(escape(document.documentId())).append(" | ").append(escape(document.category()))
                    .append(" | ").append(document.status())
                    .append(" | ").append(document.passed())
                    .append(" | ").append(document.exactMatch())
                    .append(" | ").append(document.repairAttempts())
                    .append(" | ").append(document.blockingEscape())
                    .append(" | ").append(document.initialIssueSetMatches()).append(" |\n");
        }
        sb.append('\n');

        sb.append("## 失败或非精确样本明细\n\n");
        List<DocumentReport> attention = report.documents().stream()
                .filter(d -> !d.passed() || !d.exactMatch() || !d.initialIssueSetMatches() || d.blockingEscape())
                .toList();
        if (attention.isEmpty()) {
            sb.append("全部样本精确匹配且通过。\n");
        } else {
            for (DocumentReport document : attention) {
                sb.append("- **").append(escape(document.documentId())).append("**｜状态=").append(document.status())
                        .append("｜exactMatch=").append(document.exactMatch())
                        .append("｜repairAttempts=").append(document.repairAttempts())
                        .append("｜blockingEscape=").append(document.blockingEscape())
                        .append("｜标签一致=").append(document.initialIssueSetMatches()).append("\n");
                if (document.finalMismatches().isEmpty()) {
                    sb.append("  - 失配：无\n");
                } else {
                    for (String mismatch : document.finalMismatches()) {
                        sb.append("  - 失配：").append(escape(mismatch)).append("\n");
                    }
                }
            }
        }
        return sb.toString();
    }

    private static void appendFieldTable(StringBuilder sb, List<FieldMetric> metrics) {
        sb.append("| 字段 | TP | FP | FN | Precision | Recall | F1 |\n|---|---:|---:|---:|---:|---:|---:|\n");
        for (FieldMetric metric : metrics) {
            sb.append("| `").append(metric.field()).append("` | ").append(metric.tp()).append(" | ").append(metric.fp())
                    .append(" | ").append(metric.fn()).append(" | ").append(fmt(metric.precision())).append(" | ")
                    .append(fmt(metric.recall())).append(" | ").append(fmt(metric.f1())).append(" |\n");
        }
        sb.append('\n');
    }

    private static String fmt(double value) {
        return String.format(Locale.ROOT, "%.4f", value);
    }

    private static String pct(double value) {
        return String.format(Locale.ROOT, "%.4f", value);
    }

    private static String escape(String value) {
        return value == null ? "" : value.replace("|", "\\|").replace("\n", " ");
    }
}
