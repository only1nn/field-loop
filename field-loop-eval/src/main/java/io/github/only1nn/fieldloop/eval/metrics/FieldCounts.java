package io.github.only1nn.fieldloop.eval.metrics;

import java.util.Objects;

/**
 * 描述：单个字段槽的混淆计数（TP/FP/FN）；列表子字段用虚拟路径作为槽名。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record FieldCounts(String field, long tp, long fp, long fn) {

    public FieldCounts {
        Objects.requireNonNull(field, "field");
        tp = Math.max(0, tp);
        fp = Math.max(0, fp);
        fn = Math.max(0, fn);
    }

    public FieldCounts plus(long addTp, long addFp, long addFn) {
        return new FieldCounts(field, tp + addTp, fp + addFp, fn + addFn);
    }

    public double precision() {
        long denominator = tp + fp;
        return denominator == 0 ? 1.0 : (double) tp / denominator;
    }

    public double recall() {
        long denominator = tp + fn;
        return denominator == 0 ? 1.0 : (double) tp / denominator;
    }

    public double f1() {
        double p = precision();
        double r = recall();
        return p + r == 0 ? 0.0 : 2 * p * r / (p + r);
    }
}
