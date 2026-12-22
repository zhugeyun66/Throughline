package io.throughline.application.context;

/**
 * 上下文组装失败：缺少必需材料，或材料不满足角色隔离要求。
 */
public final class ContextAssemblyException extends RuntimeException {

    public ContextAssemblyException(String message) {
        super(message);
    }
}
