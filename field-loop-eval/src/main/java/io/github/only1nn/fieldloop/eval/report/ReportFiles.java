package io.github.only1nn.fieldloop.eval.report;

import java.nio.file.Path;

/**
 * 描述：报告落盘后的两个文件路径：JSON 与 Markdown。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record ReportFiles(Path json, Path markdown) {
}
