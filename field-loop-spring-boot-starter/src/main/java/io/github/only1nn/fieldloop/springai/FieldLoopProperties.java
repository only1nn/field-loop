package io.github.only1nn.fieldloop.springai;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 描述：field-loop 自动配置属性，绑定前缀 {@code field-loop}。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
@ConfigurationProperties(prefix = "field-loop")
public class FieldLoopProperties {

    /**
     * 描述：定向修复最大轮数（默认 2，0 表示关闭修复）。
     */
    private int maxRepairAttempts = 2;

    public int getMaxRepairAttempts() {
        return maxRepairAttempts;
    }

    public void setMaxRepairAttempts(int maxRepairAttempts) {
        this.maxRepairAttempts = maxRepairAttempts;
    }
}
