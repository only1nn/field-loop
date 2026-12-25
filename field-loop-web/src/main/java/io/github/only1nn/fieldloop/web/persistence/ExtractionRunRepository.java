package io.github.only1nn.fieldloop.web.persistence;

import java.util.List;
import java.util.Optional;

/**
 * 描述：抽取运行记录存储端口，Web 层只通过该接口访问持久化实现。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public interface ExtractionRunRepository {

    void save(ExtractionRunRecord run);

    Optional<ExtractionRunRecord> findById(String id);

    /**
     * 描述：按创建时间倒序分页查询历史记录（同一时间按 id 倒序保证稳定顺序）。
     */
    List<RecentRun> findRecent(int limit, int offset);

    long count();
}
