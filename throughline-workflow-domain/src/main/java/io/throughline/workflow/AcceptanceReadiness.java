package io.throughline.workflow;

import java.util.ArrayList;
import java.util.List;

/**
 * 验收条件检查结果，对应技术方案 §7.8。全部满足后才能导出。
 *
 * @param openBlockerFindings             未关闭的 BLOCKER 评审问题数量
 * @param openMajorFindings               未关闭的 MAJOR 评审问题数量
 * @param uncoveredConfirmedRequirements  没有对应内容或可验证验收方式的确认需求数量
 * @param unapprovedScopeAdditions        未经批准的范围新增数量
 * @param unresolvedContradictions        关键流程、状态、权限和业务规则之间未解决的矛盾数量
 * @param blockingOpenItems               未关闭且未被用户接受为不阻塞交付的未决事项数量
 */
public record AcceptanceReadiness(
        int openBlockerFindings,
        int openMajorFindings,
        int uncoveredConfirmedRequirements,
        int unapprovedScopeAdditions,
        int unresolvedContradictions,
        int blockingOpenItems) {

    public AcceptanceReadiness {
        if (openBlockerFindings < 0
                || openMajorFindings < 0
                || uncoveredConfirmedRequirements < 0
                || unapprovedScopeAdditions < 0
                || unresolvedContradictions < 0
                || blockingOpenItems < 0) {
            throw new IllegalArgumentException("计数不能为负数");
        }
    }

    /** 阻塞验收的原因；为空表示满足验收条件。 */
    public List<String> blockingReasons() {
        List<String> reasons = new ArrayList<>();
        if (openBlockerFindings > 0) {
            reasons.add("存在未关闭的 BLOCKER 评审问题：" + openBlockerFindings);
        }
        if (openMajorFindings > 0) {
            reasons.add("存在未关闭的 MAJOR 评审问题：" + openMajorFindings);
        }
        if (uncoveredConfirmedRequirements > 0) {
            reasons.add("存在没有对应内容或可验证验收方式的确认需求：" + uncoveredConfirmedRequirements);
        }
        if (unapprovedScopeAdditions > 0) {
            reasons.add("存在未经批准的范围新增：" + unapprovedScopeAdditions);
        }
        if (unresolvedContradictions > 0) {
            reasons.add("关键流程、状态、权限和业务规则之间存在未解决矛盾：" + unresolvedContradictions);
        }
        if (blockingOpenItems > 0) {
            reasons.add("存在未关闭且未被用户接受为不阻塞交付的未决事项：" + blockingOpenItems);
        }
        return List.copyOf(reasons);
    }

    public boolean isReady() {
        return blockingReasons().isEmpty();
    }

    public static AcceptanceReadiness ready() {
        return new AcceptanceReadiness(0, 0, 0, 0, 0, 0);
    }
}