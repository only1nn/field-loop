package io.github.only1nn.fieldloop.core.engine;

import io.github.only1nn.fieldloop.core.model.DocumentInput;
import io.github.only1nn.fieldloop.core.model.ExtractedField;
import io.github.only1nn.fieldloop.core.model.ExtractionOutput;
import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.model.FieldDefinition;
import io.github.only1nn.fieldloop.core.model.FieldType;
import io.github.only1nn.fieldloop.core.model.Issue;
import io.github.only1nn.fieldloop.core.model.Severity;
import io.github.only1nn.fieldloop.core.model.VerificationReport;
import io.github.only1nn.fieldloop.core.spi.BusinessRule;
import io.github.only1nn.fieldloop.core.spi.RuleContext;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 描述：确定性三层校验引擎：字段类型/必填/约束、Schema 未知字段警告、跨字段业务规则；只读、不修改输出、不调用模型。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class VerificationEngine {

    private static final String SCHEMA_RULE_ID = "SCHEMA";

    private final List<BusinessRule> rules;

    public VerificationEngine(List<BusinessRule> rules) {
        this.rules = rules == null ? List.of() : List.copyOf(rules);
    }

    /**
     * 描述：校验单个抽取输出并返回完整问题报告（含 blocking 与 warning）。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public VerificationReport verify(ExtractionSchema schema, DocumentInput document, ExtractionOutput output) {
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(output, "output");
        List<Issue> issues = new ArrayList<>();
        Map<String, ExtractedField> byPath = output.fieldMap();
        for (FieldDefinition definition : schema.fields()) {
            ExtractedField field = byPath.get(definition.path());
            checkField(definition, field == null ? null : field.value(), definition.path(), issues);
        }
        for (ExtractedField field : output.fields()) {
            if (schema.field(field.path()) == null) {
                issues.add(new Issue(
                        "UNKNOWN_FIELD",
                        Severity.WARNING,
                        SCHEMA_RULE_ID,
                        List.of(field.path()),
                        "Schema 未定义字段：" + field.path(),
                        null,
                        field.value()));
            }
        }
        RuleContext context = new RuleContext(schema, document, output);
        for (BusinessRule rule : rules) {
            if (rule.schemaId().equals(schema.schemaId()) && rule.schemaVersion().equals(schema.schemaVersion())) {
                List<Issue> ruleIssues = rule.check(context);
                if (ruleIssues != null) {
                    issues.addAll(ruleIssues);
                }
            }
        }
        return new VerificationReport(issues);
    }

    private void checkField(FieldDefinition definition, Object value, String fieldPath, List<Issue> issues) {
        if (value == null) {
            if (definition.required()) {
                issues.add(schemaIssue("MISSING_FIELD", fieldPath, "必填字段缺失：" + fieldPath, "required", null));
            }
            return;
        }
        switch (definition.type()) {
            case STRING -> checkString(definition, value, fieldPath, issues);
            case DECIMAL -> checkDecimal(definition, value, fieldPath, issues);
            case DATE -> checkDate(value, fieldPath, issues);
            case INTEGER -> checkInteger(definition, value, fieldPath, issues);
            case BOOLEAN -> checkBoolean(value, fieldPath, issues);
            case LIST -> checkList(definition, value, fieldPath, issues);
        }
    }

    private void checkString(FieldDefinition definition, Object value, String fieldPath, List<Issue> issues) {
        if (!(value instanceof String text)) {
            issues.add(schemaIssue("INVALID_STRING", fieldPath, "字段应为字符串：" + fieldPath, "string", value));
            return;
        }
        if (definition.required() && text.isBlank()) {
            issues.add(schemaIssue("REQUIRED_BLANK", fieldPath, "必填字段为空：" + fieldPath, "non-blank string", text));
            return;
        }
        if (!definition.allowedValues().isEmpty() && !definition.allowedValues().contains(text)) {
            issues.add(schemaIssue("ENUM_VALUE_NOT_ALLOWED", fieldPath, "字段值不在允许范围内：" + fieldPath,
                    definition.allowedValues(), text));
        }
        if (definition.minLength() != null && text.length() < definition.minLength()) {
            issues.add(schemaIssue("STRING_TOO_SHORT", fieldPath, "字段长度小于最小值：" + fieldPath,
                    "length>=" + definition.minLength(), text.length()));
        }
        if (definition.maxLength() != null && text.length() > definition.maxLength()) {
            issues.add(schemaIssue("STRING_TOO_LONG", fieldPath, "字段长度超过最大值：" + fieldPath,
                    "length<=" + definition.maxLength(), text.length()));
        }
    }

    private void checkDecimal(FieldDefinition definition, Object value, String fieldPath, List<Issue> issues) {
        if (!(value instanceof BigDecimal decimal)) {
            issues.add(schemaIssue("INVALID_DECIMAL", fieldPath, "字段应为十进制数：" + fieldPath, "decimal", value));
            return;
        }
        if (definition.maxScale() != null) {
            int scale = Math.max(0, decimal.stripTrailingZeros().scale());
            if (scale > definition.maxScale()) {
                issues.add(schemaIssue("DECIMAL_SCALE_EXCEEDED", fieldPath, "字段小数位超过允许值：" + fieldPath,
                        "scale<=" + definition.maxScale(), decimal.toPlainString()));
            }
        }
        if (definition.minValue() != null && decimal.compareTo(definition.minValue()) < 0) {
            issues.add(schemaIssue("DECIMAL_OUT_OF_RANGE", fieldPath, "字段值小于下限：" + fieldPath,
                    ">=" + definition.minValue().toPlainString(), decimal.toPlainString()));
        }
        if (definition.maxValue() != null && decimal.compareTo(definition.maxValue()) > 0) {
            issues.add(schemaIssue("DECIMAL_OUT_OF_RANGE", fieldPath, "字段值超过上限：" + fieldPath,
                    "<=" + definition.maxValue().toPlainString(), decimal.toPlainString()));
        }
    }

    private void checkDate(Object value, String fieldPath, List<Issue> issues) {
        if (!(value instanceof LocalDate)) {
            issues.add(schemaIssue("INVALID_DATE", fieldPath, "字段应为日期：" + fieldPath, "yyyy-MM-dd date", value));
        }
    }

    private void checkInteger(FieldDefinition definition, Object value, String fieldPath, List<Issue> issues) {
        if (!(value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long
                || value instanceof BigInteger)) {
            issues.add(schemaIssue("INVALID_INTEGER", fieldPath, "字段应为整数：" + fieldPath, "integer", value));
            return;
        }
        BigDecimal numeric = new BigDecimal(value.toString());
        if (definition.minValue() != null && numeric.compareTo(definition.minValue()) < 0) {
            issues.add(schemaIssue("DECIMAL_OUT_OF_RANGE", fieldPath, "字段值小于下限：" + fieldPath,
                    ">=" + definition.minValue().toPlainString(), numeric.toPlainString()));
        }
        if (definition.maxValue() != null && numeric.compareTo(definition.maxValue()) > 0) {
            issues.add(schemaIssue("DECIMAL_OUT_OF_RANGE", fieldPath, "字段值超过上限：" + fieldPath,
                    "<=" + definition.maxValue().toPlainString(), numeric.toPlainString()));
        }
    }

    private void checkBoolean(Object value, String fieldPath, List<Issue> issues) {
        if (!(value instanceof Boolean)) {
            issues.add(schemaIssue("INVALID_BOOLEAN", fieldPath, "字段应为布尔值：" + fieldPath, "boolean", value));
        }
    }

    private void checkList(FieldDefinition definition, Object value, String fieldPath, List<Issue> issues) {
        if (!(value instanceof List<?> list)) {
            issues.add(schemaIssue("INVALID_LIST", fieldPath, "字段应为数组：" + fieldPath, "array", value));
            return;
        }
        for (int index = 0; index < list.size(); index++) {
            Object item = list.get(index);
            if (!(item instanceof Map<?, ?> map)) {
                issues.add(schemaIssue("INVALID_LIST_ITEM", fieldPath + "[" + index + "]",
                        "数组元素应为对象：" + fieldPath + "[" + index + "]", "object", item));
                continue;
            }
            for (FieldDefinition itemDefinition : definition.itemFields()) {
                checkField(itemDefinition, map.get(itemDefinition.path()), fieldPath + "[" + index + "]." + itemDefinition.path(), issues);
            }
        }
    }

    private Issue schemaIssue(String code, String fieldPath, String message, Object expected, Object actual) {
        return new Issue(code, Severity.BLOCKING, SCHEMA_RULE_ID, List.of(fieldPath), message, expected, actual);
    }
}
