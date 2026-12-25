package io.github.only1nn.fieldloop.eval.gate;

import java.util.Objects;

/**
 * 描述：单条门禁检查结果：检查项、是否通过、目标要求、实际值与说明。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record GateCheck(String id, boolean passed, String target, String actual, String message) {

    public GateCheck {
        Objects.requireNonNull(id, "id");
        target = target == null ? "" : target;
        actual = actual == null ? "" : actual;
        message = message == null ? "" : message;
    }
}
