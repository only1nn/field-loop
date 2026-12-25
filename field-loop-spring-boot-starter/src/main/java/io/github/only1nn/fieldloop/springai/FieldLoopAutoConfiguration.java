package io.github.only1nn.fieldloop.springai;

import io.github.only1nn.fieldloop.core.spi.StructuredExtractor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * 描述：field-loop Spring Boot 自动配置：存在 ChatClient.Builder 且未自定义 StructuredExtractor 时注册 Spring AI 适配器。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
@AutoConfiguration(afterName = "org.springframework.ai.model.chat.client.autoconfigure.ChatClientAutoConfiguration")
@ConditionalOnClass({ChatClient.class, StructuredExtractor.class})
@EnableConfigurationProperties(FieldLoopProperties.class)
public class FieldLoopAutoConfiguration {

    /**
     * 描述：用容器中的 ChatClient.Builder 构建适配器；用户自定义 StructuredExtractor 时不注册。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    @Bean
    @ConditionalOnBean(ChatClient.Builder.class)
    @ConditionalOnMissingBean(StructuredExtractor.class)
    public SpringAiStructuredExtractor fieldLoopSpringAiStructuredExtractor(ChatClient.Builder builder) {
        return new SpringAiStructuredExtractor(builder.build());
    }
}
