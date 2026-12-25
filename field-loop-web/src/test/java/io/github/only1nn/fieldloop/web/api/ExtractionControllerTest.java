package io.github.only1nn.fieldloop.web.api;

import io.github.only1nn.fieldloop.eval.EvalJson;
import io.github.only1nn.fieldloop.web.extraction.BankDataset;
import io.github.only1nn.fieldloop.web.extraction.ExtractionService;
import io.github.only1nn.fieldloop.web.persistence.DocumentRepository;
import io.github.only1nn.fieldloop.web.persistence.ExtractionRunRepository;
import io.github.only1nn.fieldloop.web.persistence.InMemoryDocumentRepository;
import io.github.only1nn.fieldloop.web.persistence.InMemoryExtractionRunRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ExtractionControllerTest {

    private BankDataset dataset;
    private ExtractionService service;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        dataset = new BankDataset();
        DocumentRepository documents = new InMemoryDocumentRepository();
        ExtractionRunRepository runs = new InMemoryExtractionRunRepository(documents);
        service = new ExtractionService(dataset, documents, runs);
        mockMvc = MockMvcBuilders.standaloneSetup(new ExtractionController(service, dataset))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    private BankDataset.SampleSummary sample(String prefix) {
        return dataset.samples().stream()
                .filter(item -> item.id().startsWith(prefix))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void samplesHistoryAndDetailFlow() throws Exception {
        mockMvc.perform(get("/api/samples"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(12))
                .andExpect(jsonPath("$[0].id").value(sample("01-").id()))
                .andExpect(jsonPath("$[0].filename").value("01-clean-cny.txt"))
                .andExpect(jsonPath("$[0].text").isNotEmpty());

        String body = mockMvc.perform(multipart("/api/extractions")
                        .param("mode", "replay")
                        .param("text", sample("12-").text()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REPAIRED"))
                .andExpect(jsonPath("$.mode").value("REPLAY"))
                .andExpect(jsonPath("$.filename").value("粘贴文档.txt"))
                .andExpect(jsonPath("$.outcome.status").value("REPAIRED"))
                .andExpect(jsonPath("$.outcome.output.fields").isArray())
                .andExpect(jsonPath("$.report.issues.length()").value(0))
                .andExpect(jsonPath("$.repairLog.length()").value(2))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String runId = EvalJson.MAPPER.readTree(body).get("id").asText();

        mockMvc.perform(get("/api/extractions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.items[0].id").value(runId))
                .andExpect(jsonPath("$.items[0].filename").value("粘贴文档.txt"))
                .andExpect(jsonPath("$.items[0].mode").value("REPLAY"))
                .andExpect(jsonPath("$.items[0].status").value("REPAIRED"));

        mockMvc.perform(get("/api/extractions/{id}", runId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(runId))
                .andExpect(jsonPath("$.status").value("REPAIRED"))
                .andExpect(jsonPath("$.repairLog.length()").value(2));

        mockMvc.perform(get("/api/extractions").param("page", "0").param("size", "999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(50))
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void uploadedTextFileTakesPriorityAndKeepsOriginalFilename() throws Exception {
        BankDataset.SampleSummary sample = sample("03-");
        MockMultipartFile file = new MockMultipartFile("file", "对账单-上传.md", "text/markdown",
                sample.text().getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/extractions")
                        .file(file)
                        .param("mode", "replay")
                        .param("text", "ignored text because file has priority"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filename").value("对账单-上传.md"))
                .andExpect(jsonPath("$.mode").value("REPLAY"))
                .andExpect(jsonPath("$.status").value("REPAIRED"))
                .andExpect(jsonPath("$.repairLog.length()").value(1));

        mockMvc.perform(get("/api/extractions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].filename").value("对账单-上传.md"));
    }

    @Test
    void invalidRequestsReturn400WithClearMessages() throws Exception {
        mockMvc.perform(multipart("/api/extractions").param("mode", "replay"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("请粘贴文本或上传 .txt/.md 文件"));

        mockMvc.perform(multipart("/api/extractions").param("mode", "replay").param("text", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("请粘贴文本或上传 .txt/.md 文件"));

        MockMultipartFile pdf = new MockMultipartFile("file", "statement.pdf", "application/pdf",
                "not-really-a-pdf".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/extractions").file(pdf).param("mode", "replay"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("仅支持 .txt 或 .md 文本文件"));

        mockMvc.perform(multipart("/api/extractions").param("mode", "auto").param("text", sample("01-").text()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("mode 仅支持 replay 或 live"));

        mockMvc.perform(multipart("/api/extractions").param("mode", "replay").param("text", "不在样例里的自定义文本"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("回放模式仅支持页面内置样例原文（内容需完全一致）；抽取自定义文本请切换 live 模式"));

        mockMvc.perform(get("/api/extractions").param("page", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("参数格式错误：page"));
    }

    @Test
    void missingRunReturns404() throws Exception {
        mockMvc.perform(get("/api/extractions/{id}", "missing-id"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("抽取记录不存在"));
    }
}
