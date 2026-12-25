package io.github.only1nn.fieldloop.web.extraction;

import io.github.only1nn.fieldloop.web.config.LiveModelProperties;
import io.github.only1nn.fieldloop.web.persistence.DocumentRepository;
import io.github.only1nn.fieldloop.web.persistence.ExtractionRunRepository;
import io.github.only1nn.fieldloop.web.persistence.InMemoryDocumentRepository;
import io.github.only1nn.fieldloop.web.persistence.InMemoryExtractionRunRepository;
import io.github.only1nn.fieldloop.web.persistence.RecentRun;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExtractionServiceTest {

    private final BankDataset dataset = new BankDataset();
    private final DocumentRepository documents = new InMemoryDocumentRepository();
    private final ExtractionRunRepository runs = new InMemoryExtractionRunRepository(documents);
    private final ExtractionService service = new ExtractionService(dataset, documents, runs);

    private BankDataset.SampleSummary sample(String prefix) {
        return dataset.samples().stream()
                .filter(item -> item.id().startsWith(prefix))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void replayRunIsPersistedAndReadableThroughViews() {
        BankDataset.SampleSummary sample = sample("03-");

        RunDetailView view = service.extract("  对账单-03.txt  ", sample.text(), null);

        assertThat(view.id()).isNotBlank();
        assertThat(view.documentId()).isNotBlank().isNotEqualTo(sample.id());
        assertThat(view.mode()).isEqualTo("REPLAY");
        assertThat(view.schemaId()).isEqualTo("bank-statement");
        assertThat(view.schemaVersion()).isEqualTo("1.0");
        assertThat(view.status()).isEqualTo("REPAIRED");
        assertThat(view.errorMessage()).isEmpty();
        assertThat(view.filename()).isEqualTo("对账单-03.txt");
        assertThat(view.content()).isEqualTo(sample.text());
        assertThat(view.outcome().get("status").asText()).isEqualTo("REPAIRED");
        assertThat(view.report().get("issues").size()).isZero();
        assertThat(view.repairLog().isArray()).isTrue();
        assertThat(view.repairLog().size()).isEqualTo(1);
        assertThat(view.createdAt()).isNotNull();
        assertThat(view.finishedAt()).isNotNull();
        assertThat(documents.findById(view.documentId())).isPresent();
        assertThat(runs.findById(view.id())).isPresent();

        RunPage page = service.listRuns(1, 10);
        assertThat(page.total()).isEqualTo(1);
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(10);
        assertThat(page.items()).singleElement().satisfies(item -> {
            assertThat(item.id()).isEqualTo(view.id());
            assertThat(item.filename()).isEqualTo("对账单-03.txt");
            assertThat(item.mode()).isEqualTo("REPLAY");
            assertThat(item.status()).isEqualTo("REPAIRED");
        });

        RunDetailView detail = service.findDetail(view.id()).orElseThrow();
        assertThat(detail.id()).isEqualTo(view.id());
        assertThat(detail.documentId()).isEqualTo(view.documentId());
        assertThat(detail.outcome().get("status").asText()).isEqualTo("REPAIRED");
        assertThat(detail.repairLog().size()).isEqualTo(1);
    }

    @Test
    void allBuiltInSamplesCanBeReplayedAndPassAfterRepair() {
        List<BankDataset.SampleSummary> samples = dataset.samples();
        Map<String, String> statusByPrefix = samples.stream().collect(Collectors.toMap(
                item -> item.id().substring(0, 2),
                item -> service.extract(null, item.text(), ExtractionMode.REPLAY).status()));

        assertThat(samples).hasSize(12);
        assertThat(statusByPrefix).containsEntry("01", "PASS")
                .containsEntry("02", "PASS")
                .containsEntry("03", "REPAIRED")
                .containsEntry("04", "PASS")
                .containsEntry("05", "REPAIRED")
                .containsEntry("06", "REPAIRED")
                .containsEntry("07", "REPAIRED")
                .containsEntry("08", "REPAIRED")
                .containsEntry("09", "REPAIRED")
                .containsEntry("10", "PASS")
                .containsEntry("11", "PASS")
                .containsEntry("12", "REPAIRED");
        assertThat(runs.count()).isEqualTo(12);
        assertThat(service.extract(null, sample("12-").text(), ExtractionMode.REPLAY).repairLog().size()).isEqualTo(2);
    }

    @Test
    void invalidInputIsRejectedBeforeAnyRecordIsSaved() {
        String validText = sample("01-").text();

        assertThatThrownBy(() -> service.extract("a.txt", "   ", ExtractionMode.REPLAY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("文档内容不能为空");
        assertThatThrownBy(() -> service.extract("a.txt", "a".repeat(ExtractionService.MAX_CONTENT_CHARS + 1),
                ExtractionMode.REPLAY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("文档内容过长：最多 200000 个字符");
        assertThatThrownBy(() -> service.extract("a".repeat(256), validText, ExtractionMode.REPLAY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("文件名长度不能超过 255 个字符");
        assertThatThrownBy(() -> service.extract("bad\nname.txt", validText, ExtractionMode.REPLAY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("文件名包含非法控制字符");
        assertThatThrownBy(() -> service.extract("a.txt", "这份文本不在内置样例里", ExtractionMode.REPLAY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("回放模式仅支持页面内置样例原文（内容需完全一致）；抽取自定义文本请切换 live 模式");

        assertThat(runs.count()).isZero();
        assertThat(documents.findById("anything")).isEmpty();
    }

    @Test
    void nullFilenameFallsBackToDefaultAndTrimmedContentIsAccepted() {
        BankDataset.SampleSummary sample = sample("02-");

        RunDetailView view = service.extract(null, "  " + sample.text() + "\n", ExtractionMode.REPLAY);

        assertThat(view.filename()).isEqualTo("未命名文档.txt");
        assertThat(view.status()).isEqualTo("PASS");
        assertThat(view.repairLog().size()).isZero();
        assertThat(view.content()).isEqualTo("  " + sample.text() + "\n");
    }

    @Test
    void paginationIsNormalizedAndOutOfRangePagesReturnEmptyItems() {
        service.extract("one.txt", sample("01-").text(), ExtractionMode.REPLAY);
        service.extract("two.txt", sample("02-").text(), ExtractionMode.REPLAY);
        service.extract("three.txt", sample("03-").text(), ExtractionMode.REPLAY);

        RunPage defaults = service.listRuns(0, 0);
        assertThat(defaults.page()).isEqualTo(1);
        assertThat(defaults.size()).isEqualTo(10);
        assertThat(defaults.total()).isEqualTo(3);
        assertThat(defaults.items()).hasSize(3);

        RunPage capped = service.listRuns(1, 999);
        assertThat(capped.size()).isEqualTo(50);
        assertThat(capped.items()).hasSize(3);

        RunPage secondPage = service.listRuns(2, 2);
        assertThat(secondPage.total()).isEqualTo(3);
        assertThat(secondPage.items()).hasSize(1);

        RunPage beyond = service.listRuns(5, 2);
        assertThat(beyond.total()).isEqualTo(3);
        assertThat(beyond.items()).isEmpty();
        assertThat(service.findDetail("missing")).isEmpty();
        assertThat(service.findDetail("  ")).isEmpty();
        List<RecentRun> all = defaults.items();
        assertThat(all).extracting(RecentRun::filename)
                .containsExactlyInAnyOrder("one.txt", "two.txt", "three.txt");
    }

    @Test
    void liveModeWithoutConfiguredKeyIsRejectedBeforeAnyRecordIsSaved() {
        ExtractionService liveService = new ExtractionService(dataset, documents, runs, 2, new LiveModelProperties());

        assertThatThrownBy(() -> liveService.extract("custom.txt", "自定义文本", ExtractionMode.LIVE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("field-loop.live.api-key")
                .hasMessageContaining("FIELD_LOOP_LIVE_API_KEY");
        assertThat(runs.count()).isZero();
    }

    @Test
    void negativeRepairBudgetIsRejectedAtConstruction() {
        assertThatThrownBy(() -> new ExtractionService(dataset, documents, runs, -1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("field-loop.max-repair-attempts 不能为负数");
    }

    @Test
    void extractionModesAreParsedCaseInsensitively() {
        assertThat(ExtractionMode.from(null)).isEqualTo(ExtractionMode.REPLAY);
        assertThat(ExtractionMode.from("  ")).isEqualTo(ExtractionMode.REPLAY);
        assertThat(ExtractionMode.from("Replay")).isEqualTo(ExtractionMode.REPLAY);
        assertThat(ExtractionMode.from(" LIVE ")).isEqualTo(ExtractionMode.LIVE);
        assertThatThrownBy(() -> ExtractionMode.from("auto"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("mode 仅支持 replay 或 live");
    }
}
