package io.throughline.application.input;

import io.throughline.application.context.ClarificationExchange;
import io.throughline.application.contract.ContractRef;
import io.throughline.artifact.Decision;
import io.throughline.artifact.RequirementItem;
import java.util.List;

/**
 * 需求分析师的最小必要输入包（技术方案 §9.3）。
 *
 * <p>需求分析可以读取澄清问答与当前候选条目；不接收模板、PRD 与作者上下文。
 *
 * @param roleSpecVersion      角色规范版本
 * @param taskDescription      当前任务说明
 * @param rawRequirement       用户提交的原始需求
 * @param clarificationHistory 澄清问答历史
 * @param currentBaselineVersion 当前候选基线版本，首轮为空
 * @param currentItems         当前候选条目
 * @param approvedDecisions    用户已批准的决策
 * @param contract             输出契约
 */
public record RequirementAnalysisInput(
        String roleSpecVersion,
        String taskDescription,
        String rawRequirement,
        List<ClarificationExchange> clarificationHistory,
        String currentBaselineVersion,
        List<RequirementItem> currentItems,
        List<Decision> approvedDecisions,
        ContractRef contract) {
}
