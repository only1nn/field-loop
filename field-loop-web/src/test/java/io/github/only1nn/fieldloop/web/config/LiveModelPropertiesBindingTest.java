package io.github.only1nn.fieldloop.web.config;

import io.github.only1nn.fieldloop.web.FieldLoopWebApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        classes = FieldLoopWebApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.main.banner-mode=off",
                "field-loop.live.api-key=test-key",
                "field-loop.live.base-url=http://localhost:19999/v1",
                "field-loop.live.model=test-model"
        })
class LiveModelPropertiesBindingTest {

    @Autowired
    private LiveModelProperties properties;

    @Test
    void springBootBindsLiveProperties() {
        assertThat(properties.getApiKey()).isEqualTo("test-key");
        assertThat(properties.getBaseUrl()).isEqualTo("http://localhost:19999/v1");
        assertThat(properties.getModel()).isEqualTo("test-model");
    }
}
