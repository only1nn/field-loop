package io.github.only1nn.fieldloop.core.model;

import java.util.List;
import java.util.Objects;

/**
 * 描述：抽取 Schema：带版本标识、发给模型的 JSON Schema 文本与字段定义。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record ExtractionSchema(String schemaId, String schemaVersion, String jsonSchema, List<FieldDefinition> fields) {

    public ExtractionSchema {
        Objects.requireNonNull(schemaId, "schemaId");
        Objects.requireNonNull(schemaVersion, "schemaVersion");
        jsonSchema = jsonSchema == null ? "" : jsonSchema;
        fields = fields == null ? List.of() : List.copyOf(fields);
        if (fields.isEmpty()) {
            throw new IllegalArgumentException("schema 至少需要一个字段定义");
        }
    }

    public FieldDefinition field(String path) {
        if (path == null) {
            return null;
        }
        for (FieldDefinition field : fields) {
            if (field.path().equals(path)) {
                return field;
            }
        }
        return null;
    }

    public List<String> topLevelPaths() {
        return fields.stream().map(FieldDefinition::path).toList();
    }
}
