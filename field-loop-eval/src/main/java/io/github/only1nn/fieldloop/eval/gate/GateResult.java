package io.github.only1nn.fieldloop.eval.gate;

import java.util.List;

/**
 * 描述：门禁总体结果：全部检查项与是否全部通过。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record GateResult(boolean passed, List<GateCheck> checks) {

    public GateResult {
        checks = checks == null ? List.of() : List.copyOf(checks);
    }

    public static GateResult of(List<GateCheck> checks) {
        return new GateResult(checks.stream().allMatch(GateCheck::passed), checks);
    }
}
