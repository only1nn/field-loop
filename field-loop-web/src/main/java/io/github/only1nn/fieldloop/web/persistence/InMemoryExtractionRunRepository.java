package io.github.only1nn.fieldloop.web.persistence;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 描述：内存抽取运行仓库，用于测试与本地预览。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class InMemoryExtractionRunRepository implements ExtractionRunRepository {

    private final ConcurrentMap<String, ExtractionRunRecord> store = new ConcurrentHashMap<>();
    private final DocumentRepository documentRepository;

    public InMemoryExtractionRunRepository(DocumentRepository documentRepository) {
        this.documentRepository = Objects.requireNonNull(documentRepository, "documentRepository");
    }

    @Override
    public void save(ExtractionRunRecord run) {
        Objects.requireNonNull(run, "run");
        store.put(run.id(), run);
    }

    @Override
    public Optional<ExtractionRunRecord> findById(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(store.get(id));
    }

    @Override
    public List<RecentRun> findRecent(int limit, int offset) {
        if (limit <= 0 || offset < 0) {
            return List.of();
        }
        List<ExtractionRunRecord> sorted = new ArrayList<>(store.values());
        sorted.sort(Comparator.comparing(ExtractionRunRecord::createdAt).reversed()
                .thenComparing(ExtractionRunRecord::id, Comparator.reverseOrder()));
        List<RecentRun> result = new ArrayList<>();
        for (int i = offset; i < sorted.size() && result.size() < limit; i++) {
            ExtractionRunRecord run = sorted.get(i);
            String filename = documentRepository.findById(run.documentId())
                    .map(DocumentRecord::filename).orElse("");
            result.add(new RecentRun(run.id(), filename, run.mode(), run.status(), run.latencyMs(), run.createdAt()));
        }
        return result;
    }

    @Override
    public long count() {
        return store.size();
    }
}
