package io.github.only1nn.fieldloop.core.spi;

import io.github.only1nn.fieldloop.core.model.RepairRequest;

import java.util.Optional;

/**
 * 描述：定向修复决策 SPI：根据当前报告决定目标字段与是否值得再修复一轮。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public interface Repairer {

    /**
     * 描述：规划一次修复；返回 empty 表示不修复（无可安全目标、达到上限或无需修复）。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    Optional<RepairRequest> plan(RepairPlanContext context);
}
