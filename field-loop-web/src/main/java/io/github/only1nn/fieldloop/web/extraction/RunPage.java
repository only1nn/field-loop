package io.github.only1nn.fieldloop.web.extraction;

import io.github.only1nn.fieldloop.web.persistence.RecentRun;

import java.util.List;

/**
 * 描述：历史记录分页结果。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record RunPage(List<RecentRun> items, long total, int page, int size) {
}
