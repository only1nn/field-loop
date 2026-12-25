package io.github.only1nn.fieldloop.core.engine;

import io.github.only1nn.fieldloop.core.model.ExtractedField;
import io.github.only1nn.fieldloop.core.model.FieldDefinition;
import io.github.only1nn.fieldloop.core.model.Issue;
import io.github.only1nn.fieldloop.core.model.RepairRequest;
import io.github.only1nn.fieldloop.core.spi.BusinessRule;
import io.github.only1nn.fieldloop.core.spi.RepairPlanContext;
import io.github.only1nn.fieldloop.core.spi.Repairer;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 描述：默认定向修复策略：只根据 blocking issue 选择 Schema 定义内的顶层字段；规则无法给出安全目标时不修复。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class TargetedRepairPolicy implements Repairer {

    private static final String SCHEMA_RULE_ID = "SCHEMA";

    private final List<BusinessRule> rules;

    public TargetedRepairPolicy(List<BusinessRule> rules) {
        this.rules = rules == null ? List.of() : List.copyOf(rules);
    }

    /**
     * 描述：把 blocking issue 映射为目标顶层字段；任一目标不可安全确定则不发起修复。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    @Override
    public Optional<RepairRequest> plan(RepairPlanContext context) {
        if (context.report() == null || !context.report().hasBlocking()) {
            return Optional.empty();
        }
        if (context.attemptsUsed() >= context.maxAttempts()) {
            return Optional.empty();
        }
        LinkedHashSet<String> targets = new LinkedHashSet<>();
        for (Issue issue : context.report().blocking()) {
            if (SCHEMA_RULE_ID.equals(issue.ruleId())) {
                for (String path : issue.fieldPaths()) {
                    String topLevel = topLevelPath(path);
                    if (topLevel == null || context.schema().field(topLevel) == null) {
                        return Optional.empty();
                    }
                    targets.add(topLevel);
                }
            } else {
                BusinessRule rule = findRule(issue.ruleId());
                if (rule == null || rule.repairTargets() == null || rule.repairTargets().isEmpty()) {
                    return Optional.empty();
                }
                for (String path : rule.repairTargets()) {
                    if (path == null || context.schema().field(path) == null) {
                        return Optional.empty();
                    }
                    targets.add(path);
                }
            }
        }
        if (targets.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> currentValues = new LinkedHashMap<>();
        for (String target : targets) {
            Object value = context.currentOutput().findField(target).map(ExtractedField::value).orElse(null);
            currentValues.put(target, value);
        }
        return Optional.of(new RepairRequest(
                context.schema(),
                context.document(),
                List.copyOf(targets),
                currentValues,
                context.report().blocking(),
                context.attemptsUsed() + 1));
    }

    private BusinessRule findRule(String ruleId) {
        for (BusinessRule rule : rules) {
            if (rule.id().equals(ruleId)) {
                return rule;
            }
        }
        return null;
    }

    private String topLevelPath(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        int cut = path.length();
        int bracket = path.indexOf('[');
        if (bracket >= 0) {
            cut = Math.min(cut, bracket);
        }
        int dot = path.indexOf('.');
        if (dot >= 0) {
            cut = Math.min(cut, dot);
        }
        return cut <= 0 ? null : path.substring(0, cut);
    }
}
