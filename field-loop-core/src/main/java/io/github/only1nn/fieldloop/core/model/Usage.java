package io.github.only1nn.fieldloop.core.model;

/**
 * 描述：模型 token 用量（输入、输出、总计），纯记录，不做预算调度。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record Usage(long inputTokens, long outputTokens, long totalTokens) {

    public static final Usage ZERO = new Usage(0, 0, 0);

    public Usage {
        inputTokens = Math.max(0, inputTokens);
        outputTokens = Math.max(0, outputTokens);
        totalTokens = Math.max(0, totalTokens);
    }

    public static Usage of(long inputTokens, long outputTokens) {
        return new Usage(inputTokens, outputTokens, inputTokens + outputTokens);
    }

    public Usage plus(Usage other) {
        if (other == null) {
            return this;
        }
        return new Usage(inputTokens + other.inputTokens, outputTokens + other.outputTokens, totalTokens + other.totalTokens);
    }
}
