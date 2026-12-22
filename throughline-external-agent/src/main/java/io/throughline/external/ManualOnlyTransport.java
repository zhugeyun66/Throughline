package io.throughline.external;

/**
 * 只走半自动交接的传输：没有稳定接口时使用（技术方案 §11.3）。
 *
 * <p>每次调用都明确返回“需要人工交接”，由连接器导出交接包并等待导入。
 */
public final class ManualOnlyTransport implements ExternalAgentTransport {

    private final String reason;

    public ManualOnlyTransport(String reason) {
        this.reason = reason == null || reason.isBlank() ? "未配置稳定接口" : reason;
    }

    @Override
    public ExternalAgentResponse call(ExternalAgentRequest request) {
        throw new ExternalAgentException(ExternalAgentException.Kind.MANUAL_REQUIRED, reason);
    }

    @Override
    public String name() {
        return "manual-only";
    }
}
