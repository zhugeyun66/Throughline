package io.throughline.application.contract;

import java.util.List;

/**
 * 产品方案建议契约（技术方案 §9.1）：方案分析、备选方案与取舍。
 *
 * <p>建议不是事实源：涉及新增功能、规则变化或产品取舍时必须进入用户决策流程。
 */
public record ProductDesignAdviceResult(
        String contractVersion,
        String topic,
        String analysis,
        List<Option> options,
        String recommendation,
        List<String> risks,
        List<String> relatedRequirementIds,
        boolean introducesNewDecision) {

    /**
     * 备选方案。
     *
     * @param optionId    方案编号
     * @param title       方案名称
     * @param description 方案说明
     * @param tradeoffs   取舍
     * @param impact      影响
     */
    public record Option(String optionId, String title, String description, String tradeoffs, String impact) {
    }
}
