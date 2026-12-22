package io.throughline.application.input;

import io.throughline.application.contract.ContractRef;
import io.throughline.artifact.Decision;
import io.throughline.artifact.RequirementItem;
import io.throughline.artifact.TemplateVersion;
import io.throughline.workflow.ConsultationTrigger;
import java.util.List;

/**
 * 产品需求专家的最小必要输入包（技术方案 §7.4、§9.3）。
 *
 * <p>专家是作者侧顾问：按一次明确咨询主题建立有界输入，不接收需求澄清问答与评审员上下文。
 *
 * @param roleSpecVersion   角色规范版本
 * @param trigger           咨询触发点
 * @param topic             咨询主题
 * @param question          咨询问题
 * @param baselineVersion   冻结需求基线版本
 * @param baselineItems     冻结需求条目
 * @param template          指定版本的模板包
 * @param draftPrdVersion   当前草稿版本，可为空
 * @param draftPrdMarkdown  当前草稿正文，可为空
 * @param approvedDecisions 用户已批准的决策
 * @param contract          输出契约
 */
public record ExpertConsultationInput(
        String roleSpecVersion,
        ConsultationTrigger trigger,
        String topic,
        String question,
        String baselineVersion,
        List<RequirementItem> baselineItems,
        TemplateVersion template,
        String draftPrdVersion,
        String draftPrdMarkdown,
        List<Decision> approvedDecisions,
        ContractRef contract) {
}
