package io.github.only1nn.fieldloop.core.spi;

import io.github.only1nn.fieldloop.core.model.Issue;

import java.util.List;

/**
 * 描述：确定性业务规则 SPI；规则只读，输出 blocking/warning issue，并可声明修复时允许重抽的顶层字段。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public interface BusinessRule {

    /**
     * 描述：规则唯一标识，用于 issue.ruleId 与修复目标解析。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    String id();

    /**
     * 描述：适用的 Schema 标识。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    String schemaId();

    /**
     * 描述：适用的 Schema 版本。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    String schemaVersion();

    /**
     * 描述：只读校验当前抽取输出并返回发现的问题。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    List<Issue> check(RuleContext context);

    /**
     * 描述：该规则触发修复时允许重抽的顶层字段路径；返回空表示无法安全定向修复，需要人工复核。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    default List<String> repairTargets() {
        return List.of();
    }
}
