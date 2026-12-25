package io.github.only1nn.fieldloop.eval.metrics;

import java.util.Collection;

/**
 * 描述：字段级混淆计数的微平均指标（汇总 TP/FP/FN 后计算 P/R/F1）。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record AggregateMetrics(double precision, double recall, double f1, long tp, long fp, long fn) {

    /**
     * 描述：汇总字段计数并计算 micro P/R/F1；空集合或全零分母按 1.0 处理。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public static AggregateMetrics from(Collection<FieldCounts> counts) {
        long tp = 0;
        long fp = 0;
        long fn = 0;
        for (FieldCounts count : counts) {
            tp += count.tp();
            fp += count.fp();
            fn += count.fn();
        }
        double precision = tp + fp == 0 ? 1.0 : (double) tp / (tp + fp);
        double recall = tp + fn == 0 ? 1.0 : (double) tp / (tp + fn);
        double f1 = precision + recall == 0 ? 0.0 : 2 * precision * recall / (precision + recall);
        return new AggregateMetrics(precision, recall, f1, tp, fp, fn);
    }
}
