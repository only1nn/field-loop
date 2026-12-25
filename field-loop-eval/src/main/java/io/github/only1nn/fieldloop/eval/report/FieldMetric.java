package io.github.only1nn.fieldloop.eval.report;

import io.github.only1nn.fieldloop.eval.metrics.FieldCounts;

/**
 * 描述：报告中的单字段指标行（由 FieldCounts 派生 P/R/F1）。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record FieldMetric(String field, long tp, long fp, long fn, double precision, double recall, double f1) {

    public static FieldMetric from(FieldCounts counts) {
        return new FieldMetric(counts.field(), counts.tp(), counts.fp(), counts.fn(),
                counts.precision(), counts.recall(), counts.f1());
    }
}
