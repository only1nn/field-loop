package io.github.only1nn.fieldloop.eval;

import tools.jackson.databind.json.JsonMapper;

/**
 * 描述：评测模块共享的 Jackson 3 JsonMapper（含 Java Time / BigDecimal 支持）。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class EvalJson {

    public static final JsonMapper MAPPER = JsonMapper.builder().build();

    private EvalJson() {
    }
}
