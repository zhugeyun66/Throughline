package io.throughline.application.input;

import io.throughline.application.contract.ContractRef;
import io.throughline.artifact.Decision;
import io.throughline.artifact.RequirementItem;
import java.util.List;

/**
 * 产品方案顾问的最小必要输入包（技术方案 §9.3）。
 *
 * <p>只接收明确主题、问题与相关需求条目；不接收 PRD、评审问题与作者上下文。
 */
public record ProductDesignInput(
        String roleSpecVersion,
        String topic,
        String question,
        List<RequirementItem> baselineItems,
        List<Decision> approvedDecisions,
        ContractRef contract) {
}
