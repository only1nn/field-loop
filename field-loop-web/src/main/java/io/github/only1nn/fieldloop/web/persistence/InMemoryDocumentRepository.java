package io.github.only1nn.fieldloop.web.persistence;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 描述：内存文档仓库，用于测试与本地预览。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class InMemoryDocumentRepository implements DocumentRepository {

    private final ConcurrentMap<String, DocumentRecord> store = new ConcurrentHashMap<>();

    @Override
    public void save(DocumentRecord document) {
        Objects.requireNonNull(document, "document");
        store.put(document.id(), document);
    }

    @Override
    public Optional<DocumentRecord> findById(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(store.get(id));
    }
}
