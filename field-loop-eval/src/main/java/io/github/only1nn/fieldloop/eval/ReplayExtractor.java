package io.github.only1nn.fieldloop.eval;

import io.github.only1nn.fieldloop.core.model.ExtractedField;
import io.github.only1nn.fieldloop.core.model.ExtractionOutput;
import io.github.only1nn.fieldloop.core.model.ExtractionRequest;
import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.model.RepairRequest;
import io.github.only1nn.fieldloop.core.model.Usage;
import io.github.only1nn.fieldloop.core.spi.StructuredExtractor;
import io.github.only1nn.fieldloop.eval.model.DatasetDocument;
import io.github.only1nn.fieldloop.eval.model.EvaluationDataset;
import io.github.only1nn.fieldloop.eval.model.ModelEnvelope;
import io.github.only1nn.fieldloop.eval.model.ModelField;
import io.github.only1nn.fieldloop.eval.model.ReplayScript;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 描述：离线回放抽取器：按 documentId 取首轮信封，按修复 attempt 序号取对应修复信封；不访问网络、不产生费用。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class ReplayExtractor implements StructuredExtractor {

    private final ExtractionSchema schema;
    private final Map<String, ReplayScript> scripts;

    public ReplayExtractor(ExtractionSchema schema, EvaluationDataset dataset) {
        this.schema = Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(dataset, "dataset");
        Map<String, ReplayScript> map = new LinkedHashMap<>();
        for (DatasetDocument document : dataset.documents()) {
            map.put(document.documentId(), document.script());
        }
        this.scripts = Map.copyOf(map);
    }

    @Override
    public ExtractionOutput extract(ExtractionRequest request) {
        String documentId = request.document().documentId();
        ReplayScript script = scriptFor(documentId);
        return toOutput(script.extract());
    }

    @Override
    public ExtractionOutput repair(RepairRequest request) {
        String documentId = request.document().documentId();
        ReplayScript script = scriptFor(documentId);
        int index = request.attempt() - 1;
        if (index < 0 || index >= script.repairs().size()) {
            throw new IllegalStateException("文档 " + documentId + " 缺少第 " + request.attempt() + " 轮修复回放脚本");
        }
        return toOutput(script.repairs().get(index));
    }

    private ReplayScript scriptFor(String documentId) {
        ReplayScript script = scripts.get(documentId);
        if (script == null) {
            throw new IllegalArgumentException("没有找到文档的回放脚本：" + documentId);
        }
        return script;
    }

    private ExtractionOutput toOutput(ModelEnvelope envelope) {
        List<ExtractedField> fields = new ArrayList<>();
        for (Map.Entry<String, ModelField> entry : envelope.fields().entrySet()) {
            ModelField field = entry.getValue();
            fields.add(new ExtractedField(entry.getKey(), field.value(), null, field.provenance(), field.confidence()));
        }
        return new ExtractionOutput(
                schema.schemaId(),
                schema.schemaVersion(),
                fields,
                Usage.ZERO,
                0L,
                "replay",
                "replay-fixture");
    }
}
