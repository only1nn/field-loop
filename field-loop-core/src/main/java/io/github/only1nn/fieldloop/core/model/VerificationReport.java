package io.github.only1nn.fieldloop.core.model;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 描述：确定性校验报告，区分 blocking 与 warning，并提供稳定签名。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record VerificationReport(List<Issue> issues) {

    public VerificationReport {
        issues = issues == null ? List.of() : List.copyOf(issues);
    }

    public static VerificationReport empty() {
        return new VerificationReport(List.of());
    }

    public List<Issue> blocking() {
        return issues.stream().filter(issue -> issue.severity() == Severity.BLOCKING).toList();
    }

    public List<Issue> warnings() {
        return issues.stream().filter(issue -> issue.severity() == Severity.WARNING).toList();
    }

    public boolean hasBlocking() {
        return issues.stream().anyMatch(issue -> issue.severity() == Severity.BLOCKING);
    }

    public Set<String> blockingSignatures() {
        return blocking().stream().map(Issue::signature).collect(Collectors.toCollection(java.util.LinkedHashSet::new));
    }

    public String blockingSignature() {
        return blocking().stream()
                .map(Issue::signature)
                .distinct()
                .sorted(Comparator.naturalOrder())
                .collect(Collectors.joining(";"));
    }
}
