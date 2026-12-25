package io.github.only1nn.fieldloop.eval.report;

import io.github.only1nn.fieldloop.eval.EvalJson;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * 描述：将 EvalReport 写为 JSON 与同名 Markdown 报告（UTF-8，必要时创建父目录）。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class ReportWriter {

    /**
     * 描述：写 JSON（pretty）与同目录同名 .md；返回两个实际绝对路径。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public ReportFiles write(EvalReport report, Path jsonPath) throws IOException {
        Objects.requireNonNull(report, "report");
        Objects.requireNonNull(jsonPath, "jsonPath");
        Path json = jsonPath.toAbsolutePath().normalize();
        Path parent = json.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(json, EvalJson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(report),
                StandardCharsets.UTF_8);
        String fileName = json.getFileName().toString();
        String base = fileName.endsWith(".json") ? fileName.substring(0, fileName.length() - 5) : fileName;
        Path markdown = json.resolveSibling(base + ".md");
        Files.writeString(markdown, ReportRenderer.toMarkdown(report), StandardCharsets.UTF_8);
        return new ReportFiles(json, markdown);
    }
}
