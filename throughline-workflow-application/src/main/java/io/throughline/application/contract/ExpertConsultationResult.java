package io.throughline.application.contract;

import java.util.List;

/**
 * 产品需求专家咨询结果契约（技术方案 §5.3、§7.4）。
 *
 * <p>专家意见是建议，不是事实源：涉及新增功能、规则变化、范围变化或关键假设时必须产生用户决策，
 * 由工作流进入等待用户决策状态，不允许作者自行补全。
 */
public record ExpertConsultationResult(
        String contractVersion,
        String topic,
        String advice,
        String rationale,
        String risks,
        List<String> relatedRequirementIds,
        List<String> relatedSectionKeys,
        boolean introducesNewDecision,
        DecisionRequest decisionRequest) {

    /**
     * 专家引出的用户决策项。
     *
     * @param summary               决策摘要
     * @param rationale             依据
     * @param relatedRequirementIds 关联需求条目编号
     */
    public record DecisionRequest(String summary, String rationale, List<String> relatedRequirementIds) {
    }
}
