package io.github.only1nn.fieldloop.web.config;

import com.zaxxer.hikari.HikariDataSource;
import io.github.only1nn.fieldloop.web.persistence.DocumentRepository;
import io.github.only1nn.fieldloop.web.persistence.ExtractionRunRepository;
import io.github.only1nn.fieldloop.web.persistence.JdbcDocumentRepository;
import io.github.only1nn.fieldloop.web.persistence.JdbcExtractionRunRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * 描述：仅当 field-loop.persistence=jdbc 时启用 MySQL 数据源与仓库；启动时执行幂等 schema.sql，只建本项目 f_ 前缀表。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
@Configuration
@ConditionalOnProperty(prefix = "field-loop", name = "persistence", havingValue = "jdbc")
@EnableConfigurationProperties(FieldLoopDbProperties.class)
public class FieldLoopJdbcConfiguration {

    /**
     * 描述：创建 Hikari 数据源并执行幂等建表脚本；缺少连接配置时启动失败并给出明确提示，不打印凭据。
     */
    @Bean(destroyMethod = "close")
    public HikariDataSource fieldLoopDataSource(FieldLoopDbProperties properties) {
        if (isBlank(properties.url()) || isBlank(properties.username()) || properties.password() == null) {
            throw new IllegalStateException("jdbc 持久化需要配置 FIELD_LOOP_DB_URL、FIELD_LOOP_DB_USERNAME、FIELD_LOOP_DB_PASSWORD");
        }
        HikariDataSource dataSource = new HikariDataSource();
        dataSource.setPoolName("field-loop-db");
        dataSource.setJdbcUrl(properties.url());
        dataSource.setUsername(properties.username());
        dataSource.setPassword(properties.password());
        dataSource.setDriverClassName("com.mysql.cj.jdbc.Driver");
        dataSource.setMaximumPoolSize(4);
        try {
            new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(dataSource);
        } catch (RuntimeException ex) {
            dataSource.close();
            throw new IllegalStateException("初始化 field-loop 数据库表失败（仅执行 f_ 前缀的幂等建表脚本）：" + ex.getMessage(), ex);
        }
        return dataSource;
    }

    @Bean
    public JdbcTemplate fieldLoopJdbcTemplate(HikariDataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }

    @Bean
    public DocumentRepository fieldLoopJdbcDocumentRepository(JdbcTemplate jdbcTemplate) {
        return new JdbcDocumentRepository(jdbcTemplate);
    }

    @Bean
    public ExtractionRunRepository fieldLoopJdbcRunRepository(JdbcTemplate jdbcTemplate) {
        return new JdbcExtractionRunRepository(jdbcTemplate);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
