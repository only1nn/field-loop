package io.github.only1nn.fieldloop.eval.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 描述：一次模型返回的回放信封：路径到 ModelField 的有序映射。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record ModelEnvelope(Map<String, ModelField> fields) {

    public ModelEnvelope {
        fields = fields == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(fields));
    }
}
