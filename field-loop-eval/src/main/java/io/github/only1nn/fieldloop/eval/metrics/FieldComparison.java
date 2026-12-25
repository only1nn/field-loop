package io.github.only1nn.fieldloop.eval.metrics;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 描述：一次字段级对比结果：各槽计数与具体失配描述。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record FieldComparison(Map<String, FieldCounts> counts, List<String> mismatches) {

    public FieldComparison {
        counts = counts == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(counts));
        mismatches = mismatches == null ? List.of() : List.copyOf(mismatches);
    }

    public long tp() {
        return counts.values().stream().mapToLong(FieldCounts::tp).sum();
    }

    public long fp() {
        return counts.values().stream().mapToLong(FieldCounts::fp).sum();
    }

    public long fn() {
        return counts.values().stream().mapToLong(FieldCounts::fn).sum();
    }

    public boolean exactMatch() {
        return mismatches.isEmpty();
    }
}
