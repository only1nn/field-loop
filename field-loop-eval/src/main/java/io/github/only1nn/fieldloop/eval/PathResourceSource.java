package io.github.only1nn.fieldloop.eval;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * 描述：以本地目录为根的评测数据集资源源，拒绝跳出根目录的相对路径。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class PathResourceSource implements ResourceSource {

    private final Path root;

    public PathResourceSource(Path root) {
        Objects.requireNonNull(root, "root");
        this.root = root.toAbsolutePath().normalize();
    }

    @Override
    public InputStream open(String relativePath) throws IOException {
        Objects.requireNonNull(relativePath, "relativePath");
        Path target = root.resolve(relativePath).normalize();
        if (!target.startsWith(root)) {
            throw new IOException("非法资源路径（越出数据集根目录）：" + relativePath);
        }
        return Files.newInputStream(target);
    }

    public Path root() {
        return root;
    }
}
