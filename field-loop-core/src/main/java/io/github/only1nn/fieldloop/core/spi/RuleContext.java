package io.github.only1nn.fieldloop.core.spi;

import io.github.only1nn.fieldloop.core.model.DocumentInput;
import io.github.only1nn.fieldloop.core.model.ExtractedField;
import io.github.only1nn.fieldloop.core.model.ExtractionOutput;
import io.github.only1nn.fieldloop.core.model.ExtractionSchema;

import java.util.Objects;

/**
 * 描述：确定性业务规则校验上下文：Schema、原文、当前抽取输出与按路径取值便捷方法。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record RuleContext(ExtractionSchema schema, DocumentInput document, ExtractionOutput output) {

    public RuleContext {
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(output, "output");
    }

    /**
     * 描述：取顶层字段规范化值；缺失或值为 null 时返回 null。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public Object value(String path) {
        return output.findField(path).map(ExtractedField::value).orElse(null);
    }
}
