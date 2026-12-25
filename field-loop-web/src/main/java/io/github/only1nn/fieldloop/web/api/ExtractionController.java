package io.github.only1nn.fieldloop.web.api;

import io.github.only1nn.fieldloop.web.extraction.BankDataset;
import io.github.only1nn.fieldloop.web.extraction.ExtractionMode;
import io.github.only1nn.fieldloop.web.extraction.ExtractionService;
import io.github.only1nn.fieldloop.web.extraction.RunDetailView;
import io.github.only1nn.fieldloop.web.extraction.RunPage;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * 描述：抽取 REST API：提交抽取、分页查询历史、查看详情、获取内置样例。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
@RestController
@RequestMapping("/api")
public class ExtractionController {

    private final ExtractionService service;
    private final BankDataset dataset;

    public ExtractionController(ExtractionService service, BankDataset dataset) {
        this.service = service;
        this.dataset = dataset;
    }

    /**
     * 描述：提交抽取：multipart 表单，file（.txt/.md，最大 512KB）与 text 二选一，file 优先；mode 默认 replay。
     */
    @PostMapping(value = "/extractions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public RunDetailView extract(@RequestParam(value = "text", required = false) String text,
                                 @RequestParam(value = "file", required = false) MultipartFile file,
                                 @RequestParam(value = "mode", defaultValue = "replay") String mode) throws IOException {
        ExtractionMode extractionMode = ExtractionMode.from(mode);
        if (file != null && !file.isEmpty()) {
            String filename = file.getOriginalFilename();
            if (filename == null || !isSupportedTextFile(filename)) {
                throw new IllegalArgumentException("仅支持 .txt 或 .md 文本文件");
            }
            String content = new String(file.getBytes(), StandardCharsets.UTF_8);
            return service.extract(filename, content, extractionMode);
        }
        if (text != null && !text.isBlank()) {
            return service.extract("粘贴文档.txt", text, extractionMode);
        }
        throw new IllegalArgumentException("请粘贴文本或上传 .txt/.md 文件");
    }

    @GetMapping("/extractions")
    public RunPage list(@RequestParam(value = "page", defaultValue = "1") int page,
                        @RequestParam(value = "size", defaultValue = "10") int size) {
        return service.listRuns(page, size);
    }

    @GetMapping("/extractions/{id}")
    public RunDetailView detail(@PathVariable("id") String id) {
        return service.findDetail(id).orElseThrow(() -> new NotFoundException("抽取记录不存在"));
    }

    @GetMapping("/samples")
    public List<BankDataset.SampleSummary> samples() {
        return dataset.samples();
    }

    private static boolean isSupportedTextFile(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        return lower.endsWith(".txt") || lower.endsWith(".md");
    }
}
