package io.throughline.application.agent;

import io.throughline.application.input.ExpertConsultationInput;

/**
 * 产品需求专家端口（技术方案 §9.1、§7.4）。
 *
 * <p>作为作者侧顾问，按明确主题提交咨询备忘。
 * 禁止：直接改需求基线、直接写最终 PRD。
 */
public interface ProductExpertPort {

    /**
     * 就一个咨询主题给出建议。
     *
     * @param task  任务描述
     * @param input 最小必要输入包（触发点、主题、问题、冻结需求、模板、当前草稿、已批准决策）
     * @return 原始结果，必须通过 {@code expert-consultation} 契约校验
     */
    AgentRawResponse consult(AgentTask task, ExpertConsultationInput input);
}
