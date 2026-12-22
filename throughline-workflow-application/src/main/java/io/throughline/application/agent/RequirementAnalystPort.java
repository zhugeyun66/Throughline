package io.throughline.application.agent;

import io.throughline.application.input.RequirementAnalysisInput;

/**
 * 需求分析师端口（技术方案 §9.1）。
 *
 * <p>职责：多轮追问，识别缺口、冲突和假设，维护需求清单候选稿。
 * 禁止：代替用户冻结基线。
 */
public interface RequirementAnalystPort {

    /**
     * 执行一轮需求分析。
     *
     * @param task  任务描述
     * @param input 最小必要输入包（原始需求、澄清问答、当前候选条目、已批准决策）
     * @return 原始结果，必须通过 {@code requirement-analysis} 契约校验
     */
    AgentRawResponse analyze(AgentTask task, RequirementAnalysisInput input);
}
