package io.github.only1nn.fieldloop.core.spi;

import io.github.only1nn.fieldloop.core.model.ExtractionOutput;
import io.github.only1nn.fieldloop.core.model.ExtractionRequest;
import io.github.only1nn.fieldloop.core.model.RepairRequest;

/**
 * 描述：结构化抽取器 SPI：首轮全量抽取与定向修复均由实现方负责调用模型并解析结果。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public interface StructuredExtractor {

    /**
     * 描述：对全文做首轮全量抽取。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    ExtractionOutput extract(ExtractionRequest request);

    /**
     * 描述：只针对 request.targetPaths() 做定向修复，返回包含这些目标字段的抽取输出。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    ExtractionOutput repair(RepairRequest request);
}
