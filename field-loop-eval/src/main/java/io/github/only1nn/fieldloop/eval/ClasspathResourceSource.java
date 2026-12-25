package io.github.only1nn.fieldloop.eval;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;

/**
 * 描述：以 classpath 目录为根的评测数据集资源源。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class ClasspathResourceSource implements ResourceSource {

    private final String prefix;
    private final ClassLoader classLoader;

    public ClasspathResourceSource(String prefix) {
        this(prefix, Thread.currentThread().getContextClassLoader());
    }

    public ClasspathResourceSource(String prefix, ClassLoader classLoader) {
        String trimmed = prefix == null ? "" : prefix.trim();
        while (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1);
        }
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        this.prefix = trimmed;
        this.classLoader = classLoader != null ? classLoader : ClasspathResourceSource.class.getClassLoader();
    }

    @Override
    public InputStream open(String relativePath) throws IOException {
        if (relativePath == null || relativePath.startsWith("/") || relativePath.contains("..")) {
            throw new IOException("非法 classpath 资源路径：" + relativePath);
        }
        String path = prefix.isEmpty() ? relativePath : prefix + "/" + relativePath;
        InputStream stream = classLoader.getResourceAsStream(path);
        if (stream == null) {
            throw new FileNotFoundException("classpath 资源不存在：" + path);
        }
        return stream;
    }
}
