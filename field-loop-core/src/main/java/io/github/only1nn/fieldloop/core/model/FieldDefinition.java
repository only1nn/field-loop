package io.github.only1nn.fieldloop.core.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * 描述：字段定义：路径、类型、必填、说明与规范化/约束元数据；LIST 字段可带子字段定义。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record FieldDefinition(
        String path,
        FieldType type,
        boolean required,
        String description,
        List<String> allowedValues,
        Integer maxScale,
        BigDecimal minValue,
        BigDecimal maxValue,
        Integer minLength,
        Integer maxLength,
        List<FieldDefinition> itemFields) {

    public FieldDefinition {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(type, "type");
        description = description == null ? "" : description;
        allowedValues = allowedValues == null ? List.of() : List.copyOf(allowedValues);
        itemFields = itemFields == null ? List.of() : List.copyOf(itemFields);
    }

    public static FieldDefinition string(String path, boolean required, String description) {
        return new FieldDefinition(path, FieldType.STRING, required, description, List.of(), null, null, null, null, null, List.of());
    }

    public static FieldDefinition string(String path, boolean required, String description, int minLength, int maxLength) {
        return new FieldDefinition(path, FieldType.STRING, required, description, List.of(), null, null, null, minLength, maxLength, List.of());
    }

    public static FieldDefinition enumString(String path, boolean required, String description, List<String> allowedValues) {
        return new FieldDefinition(path, FieldType.STRING, required, description, allowedValues, null, null, null, null, null, List.of());
    }

    public static FieldDefinition decimal(String path, boolean required, String description, int maxScale) {
        return new FieldDefinition(path, FieldType.DECIMAL, required, description, List.of(), maxScale, null, null, null, null, List.of());
    }

    public static FieldDefinition decimal(String path, boolean required, String description, int maxScale, BigDecimal minValue, BigDecimal maxValue) {
        return new FieldDefinition(path, FieldType.DECIMAL, required, description, List.of(), maxScale, minValue, maxValue, null, null, List.of());
    }

    public static FieldDefinition date(String path, boolean required, String description) {
        return new FieldDefinition(path, FieldType.DATE, required, description, List.of(), null, null, null, null, null, List.of());
    }

    public static FieldDefinition integer(String path, boolean required, String description) {
        return new FieldDefinition(path, FieldType.INTEGER, required, description, List.of(), null, null, null, null, null, List.of());
    }

    public static FieldDefinition bool(String path, boolean required, String description) {
        return new FieldDefinition(path, FieldType.BOOLEAN, required, description, List.of(), null, null, null, null, null, List.of());
    }

    public static FieldDefinition list(String path, boolean required, String description, List<FieldDefinition> itemFields) {
        return new FieldDefinition(path, FieldType.LIST, required, description, List.of(), null, null, null, null, null, itemFields);
    }
}
