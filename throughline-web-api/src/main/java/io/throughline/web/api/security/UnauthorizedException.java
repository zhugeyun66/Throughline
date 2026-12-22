package io.throughline.web.api.security;

/**
 * 缺少或非法的调用身份。
 */
public final class UnauthorizedException extends RuntimeException {

    public UnauthorizedException(String message) {
        super(message);
    }
}
