package io.github.only1nn.fieldloop.eval.model;

/**
 * 描述：回放夹具中的单字段信封：值、原文依据与置信度。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record ModelField(Object value, String provenance, Double confidence) {

    public ModelField {
        provenance = provenance == null ? "" : provenance;
    }
}
