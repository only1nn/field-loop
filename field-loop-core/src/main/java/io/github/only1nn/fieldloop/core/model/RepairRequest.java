package io.github.only1nn.fieldloop.core.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 描述：定向修复请求：只要求模型返回目标字段，附带原文、目标约束、当前失败值与 issue 列表。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record RepairRequest(
        ExtractionSchema schema,
        DocumentInput document,
        List<String> targetPaths,
        Map<String, Object> currentValues,
        List<Issue> issues,
        int attempt) {

    public RepairRequest {
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(document, "document");
        targetPaths = targetPaths == null ? List.of() : List.copyOf(targetPaths);
        currentValues = currentValues == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(currentValues));
        issues = issues == null ? List.of() : List.copyOf(issues);
        if (attempt < 1) {
            throw new IllegalArgumentException("attempt 必须从 1 开始");
        }
    }
}
