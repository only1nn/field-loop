package io.github.only1nn.fieldloop.eval.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 描述：单个评测文档的 gold：按 Schema 解码后的字段真值、预期初始 blocking 标签与分类。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record GoldRecord(
        String documentId,
        String category,
        Map<String, Object> fields,
        List<ExpectedIssue> expectedInitialBlockingIssues) {

    public GoldRecord {
        Objects.requireNonNull(documentId, "documentId");
        category = category == null || category.isBlank() ? "uncategorized" : category;
        fields = fields == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(fields));
        expectedInitialBlockingIssues = expectedInitialBlockingIssues == null
                ? List.of()
                : List.copyOf(expectedInitialBlockingIssues);
    }
}
