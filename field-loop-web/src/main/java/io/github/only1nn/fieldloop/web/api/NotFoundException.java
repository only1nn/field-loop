package io.github.only1nn.fieldloop.web.api;

/**
 * 描述：查询资源不存在（HTTP 404）。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
