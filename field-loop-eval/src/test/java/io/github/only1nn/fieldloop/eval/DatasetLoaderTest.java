package io.github.only1nn.fieldloop.eval;

import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.model.FieldDefinition;
import io.github.only1nn.fieldloop.eval.model.DatasetDocument;
import io.github.only1nn.fieldloop.eval.model.EvaluationDataset;
import io.github.only1nn.fieldloop.eval.model.ExpectedIssue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 描述：DatasetLoader 正常加载、gold 解码与错误提示测试。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
class DatasetLoaderTest {

    @TempDir
    Path tmp;

    @Test
    void loadsManifestGoldScriptsAndDocuments() throws IOException {
        ExtractionSchema schema = EvalFixtures.schema();
        Path root = EvalFixtures.writeDataset(tmp.resolve("ds"), EvalFixtures.repairedB());
        EvaluationDataset dataset = new DatasetLoader().load(new PathResourceSource(root), schema);

        assertThat(dataset.manifest().datasetId()).isEqualTo("demo-invoice-v1");
        assertThat(dataset.manifest().schemaId()).isEqualTo("demo.invoice");
        assertThat(dataset.manifest().schemaVersion()).isEqualTo("v1");
        assertThat(dataset.documents()).hasSize(2);

        DatasetDocument docB = dataset.documents().get(1);
        assertThat(docB.documentId()).isEqualTo("doc-b");
        assertThat(docB.sourceName()).isEqualTo("doc-b.txt");
        assertThat(docB.text()).contains("Bob");
        assertThat(docB.gold().category()).isEqualTo("repair");
        assertThat((BigDecimal) docB.gold().fields().get("amount")).isEqualByComparingTo("15.00");
        Map<?, ?> decodedItem = (Map<?, ?>) ((List<?>) docB.gold().fields().get("items")).get(1);
        assertThat(decodedItem.get("label")).isEqualTo("y");
        assertThat((BigDecimal) decodedItem.get("value")).isEqualByComparingTo("10");
        ExpectedIssue expectedIssue = docB.gold().expectedInitialBlockingIssues().get(0);
        assertThat(expectedIssue.signature()).isEqualTo("TOTAL_RULE|TOTAL_MISMATCH|amount,items");

        assertThat(docB.script().repairs()).hasSize(1);
        assertThat((BigDecimal) docB.script().extract().fields().get("amount").value()).isEqualByComparingTo("99.00");
        assertThat((BigDecimal) docB.script().repairs().get(0).fields().get("amount").value()).isEqualByComparingTo("15.00");
        assertThat(docB.script().extract().fields().get("name").provenance()).isEmpty();
        assertThat(docB.script().extract().fields().get("name").confidence()).isNull();
    }

    @Test
    void rejectsManifestSchemaVersionMismatch() throws IOException {
        ExtractionSchema schema = EvalFixtures.schema();
        ExtractionSchema anotherVersion = new ExtractionSchema("demo.invoice", "v2", "{}",
                List.of(FieldDefinition.string("name", true, "名称")));
        Path root = EvalFixtures.writeDataset(tmp.resolve("ds-version"), EvalFixtures.repairedB());

        assertThatThrownBy(() -> new DatasetLoader().load(new PathResourceSource(root), anotherVersion))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("数据集 Schema 版本不匹配");
    }

    @Test
    void rejectsMissingFixtureScriptAndDuplicateGoldDocument() throws IOException {
        ExtractionSchema schema = EvalFixtures.schema();
        Path missingRoot = EvalFixtures.writeDataset(tmp.resolve("ds-missing"), EvalFixtures.repairedB());
        Files.writeString(missingRoot.resolve("fixtures.json"), "{\"doc-a\":{\"extract\":{\"fields\":{}},\"repairs\":[]}}",
                StandardCharsets.UTF_8);
        assertThatThrownBy(() -> new DatasetLoader().load(new PathResourceSource(missingRoot), schema))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("缺少文档的回放脚本：doc-b");

        Path duplicateRoot = EvalFixtures.writeDataset(tmp.resolve("ds-duplicate"), EvalFixtures.repairedB());
        Path goldFile = duplicateRoot.resolve("gold.jsonl");
        String gold = Files.readString(goldFile, StandardCharsets.UTF_8);
        Files.writeString(goldFile, gold + gold.lines().findFirst().orElseThrow() + "\n", StandardCharsets.UTF_8);
        assertThatThrownBy(() -> new DatasetLoader().load(new PathResourceSource(duplicateRoot), schema))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("重复 documentId：doc-a");
    }
}
