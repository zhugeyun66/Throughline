package io.throughline.web.api.error;

/**
 * 资源不存在（产物修订、交接包等）。
 */
public final class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
