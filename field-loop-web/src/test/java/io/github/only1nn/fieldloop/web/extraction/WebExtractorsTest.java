package io.github.only1nn.fieldloop.web.extraction;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebExtractorsTest {

    @Test
    void liveRejectsBlankKeyWithActionableMessage() {
        for (String key : new String[]{null, "", "   "}) {
            assertThatThrownBy(() -> WebExtractors.live(key, null, null))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("field-loop.live.api-key")
                    .hasMessageContaining("FIELD_LOOP_LIVE_API_KEY")
                    .hasMessageContaining("已拒绝调用模型");
        }
    }

    @Test
    void liveBuildsExtractorWhenKeyIsPresentAndFallsBackForBlankUrlAndModel() {
        assertThat(WebExtractors.live("test-key", null, null)).isNotNull();
        assertThat(WebExtractors.live(" test-key ", "  ", "")).isNotNull();
    }
}
