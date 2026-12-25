package io.github.only1nn.fieldloop.web.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 描述：本项目数据库连接配置绑定（field-loop.db.*）；连接信息只来自环境变量或本地未跟踪配置。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
@ConfigurationProperties(prefix = "field-loop.db")
public record FieldLoopDbProperties(String url, String username, String password) {
}
