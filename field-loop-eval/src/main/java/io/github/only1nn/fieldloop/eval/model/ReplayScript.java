package io.github.only1nn.fieldloop.eval.model;

import java.util.List;
import java.util.Objects;

/**
 * 描述：单个文档的回放脚本：首轮抽取信封 + 按修复轮次顺序排列的修复信封。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record ReplayScript(ModelEnvelope extract, List<ModelEnvelope> repairs) {

    public ReplayScript {
        Objects.requireNonNull(extract, "extract");
        repairs = repairs == null ? List.of() : List.copyOf(repairs);
    }
}
