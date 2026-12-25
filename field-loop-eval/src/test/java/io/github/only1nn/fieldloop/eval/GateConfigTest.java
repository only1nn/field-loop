package io.github.only1nn.fieldloop.eval;

import io.github.only1nn.fieldloop.eval.gate.GateConfig;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 描述：GateConfig 默认值、JSON 覆盖与校验测试。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
class GateConfigTest {

    @Test
    void defaultsAndPartialJsonOverride() {
        GateConfig defaults = GateConfig.defaults();
        assertThat(defaults.minFinalMicroF1()).isEqualTo(0.95);
        assertThat(defaults.minFinalMacroF1()).isEqualTo(0.95);
        assertThat(defaults.minExactMatchRate()).isEqualTo(0.90);
        assertThat(defaults.minRepairSuccessRate()).isEqualTo(0.50);
        assertThat(defaults.maxBlockingEscapeRate()).isZero();
        assertThat(defaults.maxRepairAttempts()).isEqualTo(2);
        assertThat(defaults.maxIssueLabelMismatches()).isZero();
        assertThat(defaults.baseline().finalMicroF1()).isEqualTo(1.0);
        assertThat(defaults.baseline().finalMacroF1()).isNull();
        assertThat(defaults.baseline().exactMatchRate()).isEqualTo(1.0);
        assertThat(defaults.maxF1Drop()).isEqualTo(0.02);
        assertThat(defaults.maxExactMatchDrop()).isEqualTo(0.05);

        GateConfig custom = GateConfig.fromJson(EvalJson.MAPPER.readTree("""
                {
                  "minFinalMicroF1": 0.9,
                  "maxRepairAttempts": 3,
                  "baseline": {"finalMacroF1": 0.88}
                }
                """));
        assertThat(custom.minFinalMicroF1()).isEqualTo(0.9);
        assertThat(custom.maxRepairAttempts()).isEqualTo(3);
        assertThat(custom.minExactMatchRate()).isEqualTo(0.90);
        assertThat(custom.baseline().finalMicroF1()).isNull();
        assertThat(custom.baseline().finalMacroF1()).isEqualTo(0.88);
        assertThat(custom.baseline().exactMatchRate()).isNull();
    }

    @Test
    void rejectsOutOfRangeRate() {
        assertThatThrownBy(() -> GateConfig.fromJson(EvalJson.MAPPER.readTree("{\"minFinalMicroF1\": 1.2}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("minFinalMicroF1");
    }
}
