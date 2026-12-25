package io.github.only1nn.fieldloop.springai;

import io.github.only1nn.fieldloop.core.spi.StructuredExtractor;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 描述：自动配置条件测试：有 ChatClient.Builder 时注册适配器；无 Builder 或用户自定义抽取器时不注册。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
class FieldLoopAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(FieldLoopAutoConfiguration.class));

    @Test
    void registersAdapterWhenBuilderPresent() {
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        ChatClient chatClient = mock(ChatClient.class);
        when(builder.build()).thenReturn(chatClient);

        runner.withBean(ChatClient.Builder.class, () -> builder)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(StructuredExtractor.class);
                    assertThat(context.getBean(StructuredExtractor.class))
                            .isInstanceOf(SpringAiStructuredExtractor.class);
                    assertThat(context.getBean(FieldLoopProperties.class).getMaxRepairAttempts()).isEqualTo(2);
                });
    }

    @Test
    void skipsWhenNoBuilder() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(StructuredExtractor.class);
            assertThat(context).hasSingleBean(FieldLoopProperties.class);
        });
    }

    @Test
    void skipsWhenCustomExtractorPresent() {
        StructuredExtractor custom = mock(StructuredExtractor.class);
        ChatClient.Builder builder = mock(ChatClient.Builder.class);

        runner.withBean(StructuredExtractor.class, () -> custom)
                .withBean(ChatClient.Builder.class, () -> builder)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(StructuredExtractor.class);
                    assertThat(context.getBean(StructuredExtractor.class)).isSameAs(custom);
                });
    }

    @Test
    void bindsProperties() {
        runner.withPropertyValues("field-loop.max-repair-attempts=5")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(FieldLoopProperties.class).getMaxRepairAttempts()).isEqualTo(5);
                });
    }
}
