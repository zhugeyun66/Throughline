package io.throughline.application.input;

import io.throughline.application.contract.ContractRef;
import io.throughline.artifact.Decision;
import io.throughline.artifact.RequirementItem;
import io.throughline.artifact.ReviewFinding;
import io.throughline.artifact.TemplateVersion;
import java.util.List;

/**
 * PRD 评审员的最小必要输入包（技术方案 §2.6、§7.6、§9.3）。
 *
 * <p>评审隔离：只接收冻结需求、指定模板、PRD 正文、已批准决策和显式携带的上一轮未关闭问题。
 * 不包含作者私有上下文、需求澄清问答和未经批准的专家意见。
 *
 * @param roleSpecVersion   角色规范版本
 * @param round             评审轮次，从 1 开始
 * @param baselineVersion   冻结需求基线版本
 * @param baselineItems     冻结需求条目
 * @param template          指定版本的模板包
 * @param prdVersion        被评审的 PRD 版本
 * @param prdMarkdown       被评审的 PRD 正文
 * @param approvedDecisions 用户已批准的决策
 * @param previousFindings  上一轮仍未关闭的问题（复查必须显式携带）
 * @param contract          输出契约
 */
public record PrdReviewInput(
        String roleSpecVersion,
        int round,
        String baselineVersion,
        List<RequirementItem> baselineItems,
        TemplateVersion template,
        String prdVersion,
        String prdMarkdown,
        List<Decision> approvedDecisions,
        List<ReviewFinding> previousFindings,
        ContractRef contract) {
}
