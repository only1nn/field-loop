package io.github.only1nn.fieldloop.web.config;

import io.github.only1nn.fieldloop.web.persistence.DocumentRepository;
import io.github.only1nn.fieldloop.web.persistence.ExtractionRunRepository;
import io.github.only1nn.fieldloop.web.persistence.InMemoryDocumentRepository;
import io.github.only1nn.fieldloop.web.persistence.InMemoryExtractionRunRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 描述：默认内存仓库配置（测试与本地预览不依赖数据库）。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
@Configuration
@ConditionalOnProperty(prefix = "field-loop", name = "persistence", havingValue = "memory", matchIfMissing = true)
public class FieldLoopRepositoryConfiguration {

    @Bean
    public DocumentRepository fieldLoopInMemoryDocumentRepository() {
        return new InMemoryDocumentRepository();
    }

    @Bean
    public ExtractionRunRepository fieldLoopInMemoryRunRepository(DocumentRepository documentRepository) {
        return new InMemoryExtractionRunRepository(documentRepository);
    }
}
