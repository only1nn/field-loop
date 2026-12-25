package io.github.only1nn.fieldloop.eval;

import java.io.IOException;
import java.io.InputStream;

/**
 * 描述：数据集资源访问抽象：文件系统或 classpath，相对路径以数据集根目录为基准。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
@FunctionalInterface
public interface ResourceSource {

    /**
     * 描述：打开相对路径对应的资源流；调用方负责关闭。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    InputStream open(String relativePath) throws IOException;
}
