package io.github.only1nn.fieldloop.eval.gate;

import io.github.only1nn.fieldloop.eval.EvalJson;
import io.github.only1nn.fieldloop.eval.ResourceSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * 描述：从 classpath/文件加载 gate.json 并解析为 GateConfig。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class GateConfigLoader {

    public GateConfig load(ResourceSource source, String relativePath) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(relativePath, "relativePath");
        try (InputStream in = source.open(relativePath)) {
            return GateConfig.fromJson(EvalJson.MAPPER.readTree(in));
        } catch (IOException ex) {
            throw new IllegalArgumentException("无法读取门禁配置 " + relativePath + "：" + ex.getMessage(), ex);
        }
    }

    public GateConfig load(Path file) {
        Objects.requireNonNull(file, "file");
        try (InputStream in = Files.newInputStream(file)) {
            return GateConfig.fromJson(EvalJson.MAPPER.readTree(in));
        } catch (IOException ex) {
            throw new IllegalArgumentException("无法读取门禁配置 " + file + "：" + ex.getMessage(), ex);
        }
    }
}
