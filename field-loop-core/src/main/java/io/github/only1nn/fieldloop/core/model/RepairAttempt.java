package io.github.only1nn.fieldloop.core.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 描述：单轮定向修复审计：触发问题、目标路径、修复前后值、解决/残留问题、用量与是否推进。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record RepairAttempt(
        int attempt,
        List<Issue> triggeredIssues,
        List<String> targetPaths,
        Map<String, Object> beforeValues,
        Map<String, Object> afterValues,
        List<Issue> resolvedIssues,
        List<Issue> remainingIssues,
        Usage usage,
        long latencyMs,
        boolean progressed) {

    public RepairAttempt {
        Objects.requireNonNull(triggeredIssues, "triggeredIssues");
        Objects.requireNonNull(targetPaths, "targetPaths");
        beforeValues = beforeValues == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(beforeValues));
        afterValues = afterValues == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(afterValues));
        triggeredIssues = List.copyOf(triggeredIssues);
        targetPaths = List.copyOf(targetPaths);
        resolvedIssues = resolvedIssues == null ? List.of() : List.copyOf(resolvedIssues);
        remainingIssues = remainingIssues == null ? List.of() : List.copyOf(remainingIssues);
        usage = usage == null ? Usage.ZERO : usage;
        latencyMs = Math.max(0, latencyMs);
    }
}
