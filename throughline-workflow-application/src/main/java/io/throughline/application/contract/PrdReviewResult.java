package io.throughline.application.contract;

import java.util.List;

/**
 * PRD 评审 / 复查结果契约（技术方案 §5.3、§7.6）。
 *
 * <p>评审员只写评审报告，不修改 PRD。复查必须显式处理上一轮遗留的每个未关闭问题：
 * 关闭、撤回或重新提出，缺一即视为契约不合格。
 *
 * @param contractVersion     契约版本
 * @param summary             评审结论摘要
 * @param findings            本轮提出的问题
 * @param resolvedFindings    本轮确认关闭的问题
 * @param withdrawnFindings   本轮撤回的问题
 * @param userDecisionRequest 需要用户决策的事项，可为空
 */
public record PrdReviewResult(
        String contractVersion,
        String summary,
        List<Finding> findings,
        List<Resolution> resolvedFindings,
        List<Withdrawal> withdrawnFindings,
        DecisionRequest userDecisionRequest) {

    /**
     * 评审问题。
     *
     * @param findingId             问题编号
     * @param type                  问题类型，取值见 {@code io.throughline.artifact.ReviewFinding.Type}
     * @param severity              严重程度：BLOCKER / MAJOR / MINOR / SUGGESTION
     * @param relatedRequirementIds 关联需求条目编号
     * @param prdEvidence           PRD 证据位置（BLOCKER 与 MAJOR 必填）
     * @param description           问题说明
     * @param suggestion            修订建议
     */
    public record Finding(
            String findingId,
            String type,
            String severity,
            List<String> relatedRequirementIds,
            String prdEvidence,
            String description,
            String suggestion) {
    }

    /**
     * 关闭问题。
     *
     * @param findingId  问题编号
     * @param resolution 关闭说明
     */
    public record Resolution(String findingId, String resolution) {
    }

    /**
     * 撤回问题。
     *
     * @param findingId 问题编号
     * @param reason    撤回原因
     */
    public record Withdrawal(String findingId, String reason) {
    }

    /**
     * 需要用户决策的事项。
     *
     * @param summary               决策摘要
     * @param rationale             依据
     * @param relatedRequirementIds 关联需求条目编号
     */
    public record DecisionRequest(String summary, String rationale, List<String> relatedRequirementIds) {
    }
}
