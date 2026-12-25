package io.github.only1nn.fieldloop.core.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 描述：一次抽取/修复模型返回的字段输出及用量、耗时、抽取器元信息。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record ExtractionOutput(
        String schemaId,
        String schemaVersion,
        List<ExtractedField> fields,
        Usage usage,
        long latencyMs,
        String extractor,
        String model) {

    public ExtractionOutput {
        schemaId = schemaId == null ? "" : schemaId;
        schemaVersion = schemaVersion == null ? "" : schemaVersion;
        fields = fields == null ? List.of() : List.copyOf(fields);
        usage = usage == null ? Usage.ZERO : usage;
        latencyMs = Math.max(0, latencyMs);
        extractor = extractor == null ? "" : extractor;
        model = model == null ? "" : model;
    }

    public Optional<ExtractedField> findField(String path) {
        return fields.stream().filter(field -> field.path().equals(path)).findFirst();
    }

    public Map<String, Object> valueMap() {
        Map<String, Object> values = new LinkedHashMap<>();
        for (ExtractedField field : fields) {
            values.put(field.path(), field.value());
        }
        return Collections.unmodifiableMap(values);
    }

    public Map<String, ExtractedField> fieldMap() {
        Map<String, ExtractedField> map = new LinkedHashMap<>();
        for (ExtractedField field : fields) {
            map.put(field.path(), field);
        }
        return Collections.unmodifiableMap(map);
    }

    public ExtractionOutput withFields(List<ExtractedField> newFields) {
        return new ExtractionOutput(schemaId, schemaVersion, newFields, usage, latencyMs, extractor, model);
    }

    public ExtractionOutput withMetrics(Usage newUsage, long newLatencyMs) {
        return new ExtractionOutput(schemaId, schemaVersion, fields, newUsage, newLatencyMs, extractor, model);
    }
}
