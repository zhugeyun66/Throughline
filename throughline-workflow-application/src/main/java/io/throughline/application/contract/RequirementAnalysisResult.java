package io.throughline.application.contract;

import java.util.List;

/**
 * 需求分析结果契约（技术方案 §5.3）：更新后的需求条目、仍需用户回答的问题、已做假设、与上一版的差异。
 *
 * <p>枚举类字段使用字符串，取值范围由 Schema 的 {@code enum} 约束，映射到领域枚举时由步骤的语义校验复核。
 */
public record RequirementAnalysisResult(
        String contractVersion,
        String summary,
        List<Item> items,
        List<Question> questions,
        List<String> assumptions,
        List<Change> changesFromPrevious) {

    /**
     * 需求清单条目。
     *
     * @param itemId       条目编号
     * @param kind         条目类型，取值见 {@code io.throughline.artifact.RequirementItem.Kind}
     * @param statement    条目陈述
     * @param source       内容来源：USER_CONFIRMED / AGENT_INFERRED
     * @param acceptance   验收条件，可为空
     * @param openQuestion 是否未决项
     * @param blocksFreeze 未决项是否阻塞冻结
     */
    public record Item(
            String itemId,
            String kind,
            String statement,
            String source,
            Acceptance acceptance,
            boolean openQuestion,
            boolean blocksFreeze) {
    }

    /**
     * 验收条件。
     *
     * @param description 验收条件描述
     * @param verifiable  是否可验证
     * @param toBeRefined 是否明确标记为待细化
     */
    public record Acceptance(String description, boolean verifiable, boolean toBeRefined) {
    }

    /**
     * 需要用户回答的问题。
     *
     * @param questionId      问题编号
     * @param question        问题
     * @param reason          提问原因
     * @param options         可选项
     * @param impact          不回答的影响
     * @param recommendation  推荐项
     * @param allowsUndecided 是否支持“暂不确定”
     */
    public record Question(
            String questionId,
            String question,
            String reason,
            List<String> options,
            String impact,
            String recommendation,
            boolean allowsUndecided) {
    }

    /**
     * 与上一版候选稿的差异。
     *
     * @param itemId 条目编号
     * @param change ADDED / MODIFIED / REMOVED
     * @param note   差异说明
     */
    public record Change(String itemId, String change, String note) {
    }
}
