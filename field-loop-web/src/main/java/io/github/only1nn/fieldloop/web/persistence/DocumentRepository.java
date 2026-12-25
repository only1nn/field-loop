package io.github.only1nn.fieldloop.web.persistence;

import java.util.Optional;

/**
 * 描述：文档存储端口，Web 层只通过该接口访问持久化实现。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public interface DocumentRepository {

    void save(DocumentRecord document);

    Optional<DocumentRecord> findById(String id);
}
