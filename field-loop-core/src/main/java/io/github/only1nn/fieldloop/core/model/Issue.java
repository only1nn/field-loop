package io.github.only1nn.fieldloop.core.model;

import java.util.List;
import java.util.Objects;

/**
 * 描述：统一校验问题模型；signature 由 ruleId + code + 排序后的字段路径组成，供无进展判定。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record Issue(
        String code,
        Severity severity,
        String ruleId,
        List<String> fieldPaths,
        String message,
        Object expected,
        Object actual) {

    public Issue {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(severity, "severity");
        ruleId = ruleId == null ? "" : ruleId;
        fieldPaths = fieldPaths == null ? List.of() : List.copyOf(fieldPaths);
        message = message == null ? "" : message;
    }

    public String signature() {
        List<String> sorted = fieldPaths.stream().distinct().sorted().toList();
        return ruleId + "|" + code + "|" + String.join(",", sorted);
    }
}
