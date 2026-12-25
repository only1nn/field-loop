package io.github.only1nn.fieldloop.eval.model;

import java.util.Objects;

/**
 * 描述：数据集清单：数据集标识、Schema 标识与版本、说明。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record DatasetManifest(String datasetId, String schemaId, String schemaVersion, String description) {

    public DatasetManifest {
        Objects.requireNonNull(datasetId, "datasetId");
        Objects.requireNonNull(schemaId, "schemaId");
        Objects.requireNonNull(schemaVersion, "schemaVersion");
        description = description == null ? "" : description;
    }
}
