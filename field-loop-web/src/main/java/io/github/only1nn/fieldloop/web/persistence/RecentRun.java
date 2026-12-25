package io.github.only1nn.fieldloop.web.persistence;

import java.time.Instant;

/**
 * 描述：历史记录列表项，只含列表页所需字段。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record RecentRun(String id, String filename, String mode, String status, long latencyMs, Instant createdAt) {
}
