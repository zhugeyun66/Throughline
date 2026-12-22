package io.throughline.application.agent;

import io.throughline.application.input.ProductDesignInput;

/**
 * 产品方案顾问端口（技术方案 §9.1，可选角色）。
 *
 * <p>职责：提供产品流程、功能拆分和方案取舍建议。
 * 禁止：直接修改 PRD 或覆盖评审结论。
 */
public interface ProductDesignAdvisorPort {

    /**
     * 就一个明确主题给出方案建议。
     *
     * @param task  任务描述
     * @param input 最小必要输入包（主题、问题、相关需求条目、已批准决策）
     * @return 原始结果，必须通过 {@code product-design-advice} 契约校验
     */
    AgentRawResponse advise(AgentTask task, ProductDesignInput input);
}
