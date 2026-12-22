package io.throughline.springai.model;

/**
 * 直连模型网关端口：封装 Spring AI ChatClient 调用，便于在测试中替换。
 */
@FunctionalInterface
public interface StructuredModelGateway {

    /** 调用模型，返回未经校验的原始结果。 */
    ModelInvocationResult invoke(StructuredModelRequest request);
}
