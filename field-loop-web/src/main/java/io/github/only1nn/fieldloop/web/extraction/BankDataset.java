package io.github.only1nn.fieldloop.web.extraction;

import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.spi.BusinessRule;
import io.github.only1nn.fieldloop.core.spi.StructuredExtractor;
import io.github.only1nn.fieldloop.eval.ClasspathResourceSource;
import io.github.only1nn.fieldloop.eval.DatasetLoader;
import io.github.only1nn.fieldloop.eval.ReplayExtractor;
import io.github.only1nn.fieldloop.eval.model.DatasetDocument;
import io.github.only1nn.fieldloop.eval.model.EvaluationDataset;
import io.github.only1nn.fieldloop.web.bank.BankStatementRules;
import io.github.only1nn.fieldloop.web.bank.BankStatementSchema;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 描述：加载内置 bank-statement-v1 合成数据集，并提供 Schema、规则、页面样例摘要与按原文匹配的 replay 抽取器。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
@Component
public class BankDataset {

    public static final String RESOURCE_ROOT = "datasets/bank-statement-v1";
    private static final String SAMPLE_RESOURCE_DIR = RESOURCE_ROOT + "/documents/";

    private final ExtractionSchema schema = new BankStatementSchema().schema();
    private final List<BusinessRule> rules = BankStatementRules.all();
    private final EvaluationDataset dataset;
    private final List<SampleSummary> samples;

    public BankDataset() {
        this.dataset = new DatasetLoader().load(new ClasspathResourceSource(RESOURCE_ROOT), schema);
        List<SampleSummary> summaries = new ArrayList<>();
        for (DatasetDocument document : dataset.documents()) {
            summaries.add(new SampleSummary(
                    document.documentId(),
                    document.sourceName(),
                    document.gold().category(),
                    document.text()));
        }
        this.samples = List.copyOf(summaries);
    }

    public ExtractionSchema schema() {
        return schema;
    }

    public List<BusinessRule> rules() {
        return rules;
    }

    public EvaluationDataset dataset() {
        return dataset;
    }

    public List<SampleSummary> samples() {
        return samples;
    }

    /**
     * 描述：按去掉首尾空白后的原文匹配内置样例；找不到时返回空，供调用方给出清晰提示。
     */
    public Optional<DatasetDocument> findReplaySample(String text) {
        if (text == null) {
            return Optional.empty();
        }
        String normalized = text.strip();
        return dataset.documents().stream()
                .filter(document -> document.text().strip().equals(normalized))
                .findFirst();
    }

    /**
     * 描述：为该样例构造只含一份脚本的 ReplayExtractor（documentId 与样例 id 一致）。
     */
    public StructuredExtractor replayExtractor(DatasetDocument sample) {
        Objects.requireNonNull(sample, "sample");
        EvaluationDataset single = new EvaluationDataset(dataset.manifest(), List.of(sample));
        return new ReplayExtractor(schema, single);
    }

    public static String sampleResourceDir() {
        return SAMPLE_RESOURCE_DIR;
    }

    /**
     * 描述：页面样例摘要：id、文件名、类别与原文。
     */
    public record SampleSummary(String id, String filename, String category, String text) {
    }
}
