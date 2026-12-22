package io.throughline.web.api.dto;

import java.util.Map;

/**
 * 命令请求 DTO（技术方案 §14.1）。
 *
 * <p>所有写操作携带幂等键与期望的工作流版本；身份来自请求头，不在请求体里。
 */
public final class WorkflowRequests {

    private WorkflowRequests() {
    }

    /**
     * 创建项目工作流并提交原始需求。
     *
     * @param templateVersion 项目当前的模板版本
     * @param rawRequirement  原始需求
     * @param idempotencyKey  幂等键
     */
    public record CreateWorkflow(String templateVersion, String rawRequirement, String idempotencyKey) {
    }

    /**
     * 回答澄清问题。
     *
     * @param answers         问答编号到回答的映射
     * @param idempotencyKey  幂等键
     * @param expectedVersion 期望的工作流版本
     */
    public record AnswerClarifications(Map<String, String> answers, String idempotencyKey, long expectedVersion) {
    }

    /**
     * 不带业务载荷的命令：要求继续修改基线、确认冻结基线、导出。
     *
     * @param idempotencyKey  幂等键
     * @param expectedVersion 期望的工作流版本
     */
    public record SimpleCommand(String idempotencyKey, long expectedVersion) {
    }

    /**
     * 按需发起专家咨询。
     *
     * @param topic           咨询主题
     * @param question        咨询问题
     * @param idempotencyKey  幂等键
     * @param expectedVersion 期望的工作流版本
     */
    public record RequestConsultation(String topic, String question, String idempotencyKey, long expectedVersion) {
    }

    /**
     * 批准或拒绝一个待决策事项。
     *
     * @param approve         是否批准
     * @param idempotencyKey  幂等键
     * @param expectedVersion 期望的工作流版本
     */
    public record Decide(boolean approve, String idempotencyKey, long expectedVersion) {
    }
}
