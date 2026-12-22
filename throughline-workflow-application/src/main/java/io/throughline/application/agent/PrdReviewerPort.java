package io.throughline.application.agent;

import io.throughline.application.input.PrdReviewInput;

/**
 * PRD 评审员端口（技术方案 §9.1、§7.6）。
 *
 * <p>评审在隔离会话中执行：只接收冻结需求、指定模板、PRD 正文、已批准决策和显式携带的上一轮问题。
 * 禁止：修改 PRD、读取作者私有上下文与未批准专家意见。
 */
public interface PrdReviewerPort {

    /**
     * 独立评审或复查 PRD。
     *
     * @param task  任务描述
     * @param input 最小必要输入包（评审隔离，见 {@code ContextAssembler#assembleReview}）
     * @return 原始结果，必须通过 {@code prd-review} 契约校验
     */
    AgentRawResponse review(AgentTask task, PrdReviewInput input);
}
