package io.github.only1nn.fieldloop.web.extraction;

import java.util.Locale;

/**
 * 描述：抽取模式：REPLAY 使用内置合成样例回放（离线、无费用），LIVE 调用真实模型（需环境变量配置 Key）。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public enum ExtractionMode {
    REPLAY,
    LIVE;

    public static ExtractionMode from(String value) {
        if (value == null || value.isBlank()) {
            return REPLAY;
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "replay" -> REPLAY;
            case "live" -> LIVE;
            default -> throw new IllegalArgumentException("mode 仅支持 replay 或 live");
        };
    }
}
