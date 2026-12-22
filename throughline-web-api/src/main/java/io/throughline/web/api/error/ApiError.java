package io.throughline.web.api.error;

import java.time.Instant;

/**
 * 统一错误模型（技术方案 §14.1）。
 *
 * @param code      错误编码
 * @param message   可读说明
 * @param path      请求路径
 * @param timestamp 发生时间
 */
public record ApiError(String code, String message, String path, Instant timestamp) {

    public static ApiError of(String code, String message, String path) {
        return new ApiError(code, message, path, Instant.now());
    }
}
