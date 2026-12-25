package io.github.only1nn.fieldloop.eval.model;

import java.util.List;
import java.util.Objects;

/**
 * 描述：gold 中预期的初始 blocking 问题标签（只记录 ruleId/code/fieldPaths，签名与核心 Issue 一致）。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record ExpectedIssue(String ruleId, String code, List<String> fieldPaths) {

    public ExpectedIssue {
        Objects.requireNonNull(ruleId, "ruleId");
        Objects.requireNonNull(code, "code");
        fieldPaths = fieldPaths == null ? List.of() : List.copyOf(fieldPaths);
    }

    public String signature() {
        List<String> sorted = fieldPaths.stream().distinct().sorted().toList();
        return ruleId + "|" + code + "|" + String.join(",", sorted);
    }
}
