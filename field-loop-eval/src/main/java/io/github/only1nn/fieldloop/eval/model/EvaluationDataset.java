package io.github.only1nn.fieldloop.eval.model;

import java.util.List;
import java.util.Objects;

/**
 * 描述：加载完成的评测数据集：manifest 与文档列表。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record EvaluationDataset(DatasetManifest manifest, List<DatasetDocument> documents) {

    public EvaluationDataset {
        Objects.requireNonNull(manifest, "manifest");
        documents = documents == null ? List.of() : List.copyOf(documents);
    }
}
