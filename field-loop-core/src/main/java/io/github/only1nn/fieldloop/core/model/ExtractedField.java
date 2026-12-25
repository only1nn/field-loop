package io.github.only1nn.fieldloop.core.model;

import java.util.Objects;

/**
 * 描述：单个字段的抽取结果：规范化值、原始值、原文依据与可选置信度。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record ExtractedField(String path, Object value, Object rawValue, String provenance, Double confidence) {

    public ExtractedField {
        Objects.requireNonNull(path, "path");
    }

    public ExtractedField withValue(Object newValue, Object newRawValue) {
        return new ExtractedField(path, newValue, newRawValue, provenance, confidence);
    }
}
