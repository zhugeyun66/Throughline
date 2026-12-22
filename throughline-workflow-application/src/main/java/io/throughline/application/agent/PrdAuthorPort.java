package io.throughline.application.agent;

import io.throughline.application.input.PrdAuthoringInput;

/**
 * PRD 作者端口（技术方案 §9.1）。
 *
 * <p>WorkBuddy 是 PRD 内容的唯一作者：按冻结需求与指定模板编写或修订。
 * 禁止：自行扩大冻结范围。
 */
public interface PrdAuthorPort {

    /**
     * 编写或修订 PRD。
     *
     * @param task  任务描述
     * @param input 最小必要输入包（冻结需求、模板包、已批准决策、待处理评审问题与结构问题）
     * @return 原始结果，必须通过 {@code prd-draft} 契约校验
     */
    AgentRawResponse draft(AgentTask task, PrdAuthoringInput input);
}
