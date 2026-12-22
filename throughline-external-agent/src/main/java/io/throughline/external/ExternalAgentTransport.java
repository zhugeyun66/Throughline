package io.throughline.external;

/**
 * 外部 Agent 传输端口（技术方案 §11.1、§11.2）。
 *
 * <p>具体传输方式（HTTP、SDK、受限进程）在技术验证后确定，不写死在领域层；
 * 实现只负责把请求送出去并把原始响应取回来，不做契约校验。
 */
@FunctionalInterface
public interface ExternalAgentTransport {

    /**
     * 执行一次调用。
     *
     * @throws ExternalAgentException 调用失败；类型决定是否可重试
     */
    ExternalAgentResponse call(ExternalAgentRequest request);

    /** 传输名称，用于日志与指标。 */
    default String name() {
        return getClass().getSimpleName();
    }
}
