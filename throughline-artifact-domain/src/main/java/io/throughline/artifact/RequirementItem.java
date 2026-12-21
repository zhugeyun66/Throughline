package io.throughline.artifact;

import java.util.Objects;

/**
 * 需求清单条目（技术方案 §7.1）。
 *
 * <p>未决项必须进入需求清单并标明是否阻塞冻结；用户确认内容与推测内容必须可区分。
 *
 * @param itemId       条目编号
 * @param kind         条目类型
 * @param statement    条目陈述
 * @param source       内容来源：用户确认或 Agent 推测
 * @param acceptance   验收条件，可为空
 * @param openQuestion 是否未决项
 * @param blocksFreeze 未决项是否阻塞冻结
 */
public record RequirementItem(
        String itemId,
        Kind kind,
        String statement,
        Source source,
        AcceptanceCriterion acceptance,
        boolean openQuestion,
        boolean blocksFreeze) {

    public enum Kind {
        GOAL,
        USER_SCENARIO,
        SCOPE,
        NON_GOAL,
        FUNCTIONAL,
        BUSINESS_RULE,
        DATA_PERMISSION,
        EXTERNAL_DEPENDENCY,
        NON_FUNCTIONAL
    }

    public enum Source {
        USER_CONFIRMED,
        AGENT_INFERRED
    }

    /**
     * 验收条件。
     *
     * @param description 验收条件描述
     * @param verifiable  是否可验证
     * @param toBeRefined 是否明确标记为待细化
     */
    public record AcceptanceCriterion(String description, boolean verifiable, boolean toBeRefined) {

        public AcceptanceCriterion {
            Texts.requireText(description, "acceptance.description");
        }

        /** 满足冻结要求：可验证，或明确标记为待细化（技术方案 §7.2）。 */
        public boolean isSatisfied() {
            return verifiable || toBeRefined;
        }
    }

    public RequirementItem {
        Texts.requireText(itemId, "itemId");
        Objects.requireNonNull(kind, "kind");
        Texts.requireText(statement, "statement");
        Objects.requireNonNull(source, "source");
    }

    public static RequirementItem confirmed(String itemId, Kind kind, String statement) {
        return new RequirementItem(itemId, kind, statement, Source.USER_CONFIRMED, null, false, false);
    }

    public static RequirementItem inferred(String itemId, Kind kind, String statement) {
        return new RequirementItem(itemId, kind, statement, Source.AGENT_INFERRED, null, false, false);
    }

    public static RequirementItem openQuestion(String itemId, Kind kind, String statement, Source source, boolean blocksFreeze) {
        return new RequirementItem(itemId, kind, statement, source, null, true, blocksFreeze);
    }

    public static RequirementItem functional(
            String itemId, String statement, Source source, AcceptanceCriterion acceptance) {
        return new RequirementItem(itemId, Kind.FUNCTIONAL, statement, source, acceptance, false, false);
    }

    public boolean isFunctional() {
        return kind == Kind.FUNCTIONAL;
    }

    public boolean isOpen() {
        return openQuestion;
    }

    /** 未决且阻塞冻结。 */
    public boolean blocksFreeze() {
        return openQuestion && blocksFreeze;
    }

    /** 是否具备冻结所需的验收条件（仅对功能需求有意义）。 */
    public boolean hasAcceptance() {
        return acceptance != null && acceptance.isSatisfied();
    }
}