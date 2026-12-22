package io.throughline.application.input;

import io.throughline.application.contract.ContractRef;
import io.throughline.artifact.Decision;
import io.throughline.artifact.ExpertConsultation;
import io.throughline.artifact.RequirementItem;
import io.throughline.artifact.ReviewFinding;
import io.throughline.artifact.TemplateVersion;
import java.util.List;

/**
 * PRD 作者的最小必要输入包（技术方案 §7.3、§9.3）。
 *
 * <p>只接收冻结需求、指定模板版本、模板填写规则、已批准决策和待处理问题；
 * 不接收全部历史聊天、需求澄清问答与评审员私有上下文。
 *
 * @param roleSpecVersion   角色规范版本
 * @param mode              编写或修订
 * @param baselineVersion   冻结需求基线版本
 * @param baselineItems     冻结需求条目
 * @param template          指定版本的模板包（骨架、结构规则、写作规范、示例、校验规则）
 * @param approvedDecisions 用户已批准的决策
 * @param expertAdvice      作者侧专家意见（待处置或已采纳）
 * @param findingsToAddress 需要处理的评审问题
 * @param currentPrdVersion 当前 PRD 版本，修订时存在
 * @param currentPrdMarkdown 当前 PRD 正文，修订时存在
 * @param structureIssues   结构检查返回的问题编码与说明
 * @param contract          输出契约
 */
public record PrdAuthoringInput(
        String roleSpecVersion,
        AuthoringMode mode,
        String baselineVersion,
        List<RequirementItem> baselineItems,
        TemplateVersion template,
        List<Decision> approvedDecisions,
        List<ExpertConsultation> expertAdvice,
        List<ReviewFinding> findingsToAddress,
        String currentPrdVersion,
        String currentPrdMarkdown,
        List<String> structureIssues,
        ContractRef contract) {
}
