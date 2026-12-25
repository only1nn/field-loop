package io.github.only1nn.fieldloop.web.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LiveModelPropertiesTest {

    @Test
    void defaultsMatchDocumentedValues() {
        LiveModelProperties properties = new LiveModelProperties();

        assertThat(properties.getApiKey()).isEmpty();
        assertThat(properties.getBaseUrl()).isEqualTo("https://api.openai.com/v1");
        assertThat(properties.getModel()).isEqualTo("gpt-4o-mini");
    }

    @Test
    void settersUpdateAllLiveValues() {
        LiveModelProperties properties = new LiveModelProperties();
        properties.setApiKey("test-key");
        properties.setBaseUrl("http://localhost:19999/v1");
        properties.setModel("test-model");

        assertThat(properties.getApiKey()).isEqualTo("test-key");
        assertThat(properties.getBaseUrl()).isEqualTo("http://localhost:19999/v1");
        assertThat(properties.getModel()).isEqualTo("test-model");
    }
}
