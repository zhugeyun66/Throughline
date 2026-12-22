package io.throughline.springai.tools;

/**
 * 工具调用被拒绝或执行失败；带确定性错误编码，供 MCP 结果与审计记录使用。
 */
public final class ToolException extends RuntimeException {

    private final String code;

    public ToolException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
