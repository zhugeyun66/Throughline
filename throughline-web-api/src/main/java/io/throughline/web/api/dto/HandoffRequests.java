package io.throughline.web.api.dto;

/**
 * 半自动交接包导入请求（技术方案 §11.3）。
 *
 * @param payload 人工在外部 Agent 中完成后回填的契约 JSON 结果
 */
public final class HandoffRequests {

    private HandoffRequests() {
    }

    /**
     * 导入交接结果。
     *
     * @param payload 契约 JSON 载荷
     */
    public record ImportResult(String payload) {
    }
}
