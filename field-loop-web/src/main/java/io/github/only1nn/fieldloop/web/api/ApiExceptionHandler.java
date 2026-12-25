package io.github.only1nn.fieldloop.web.api;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 描述：REST API 统一异常处理：输入/配置错误 400、记录不存在 404、上传超限 400、未知异常 500；不向客户端回显内部细节与凭据。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiError badRequest(IllegalArgumentException ex) {
        return new ApiError(error(ex.getMessage(), "请求参数错误"));
    }

    @ExceptionHandler(IllegalStateException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiError notConfigured(IllegalStateException ex) {
        return new ApiError(error(ex.getMessage(), "服务暂不可用"));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiError uploadTooLarge(MaxUploadSizeExceededException ex) {
        return new ApiError("上传文件过大：最大 512KB");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiError argumentTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return new ApiError("参数格式错误：" + ex.getName());
    }

    @ExceptionHandler(NotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ApiError notFound(NotFoundException ex) {
        return new ApiError(error(ex.getMessage(), "记录不存在"));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ApiError resourceNotFound(NoResourceFoundException ex) {
        return new ApiError("请求的资源不存在");
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ApiError unexpected(Exception ex) {
        log.error("API 处理失败，异常类型：{}", ex.getClass().getName());
        return new ApiError("服务内部错误");
    }

    private static String error(String message, String fallback) {
        return message == null || message.isBlank() ? fallback : message;
    }
}
