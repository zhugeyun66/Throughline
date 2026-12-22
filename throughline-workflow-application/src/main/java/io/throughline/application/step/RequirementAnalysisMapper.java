package io.throughline.application.step;

import io.throughline.application.context.ClarificationExchange;
import io.throughline.application.contract.ContractViolation;
import io.throughline.application.contract.RequirementAnalysisResult;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.RequirementItem;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 需求分析结果映射：把契约结果映射为候选需求基线与澄清问题，并做语义校验。
 *
 * <p>语义校验是确定性的：编号唯一、枚举取值有效、未提问时基线必须满足冻结前置条件。
 */
final class RequirementAnalysisMapper {

    private RequirementAnalysisMapper() {
    }

    /**
     * 映射结果。
     *
     * @param baseline   候选需求基线，存在校验问题时为空
     * @param exchanges  待用户回答的澄清问题
     * @param violations 语义校验问题
     */
    record Mapped(RequirementBaseline baseline, List<ClarificationExchange> exchanges, List<ContractViolation> violations) {
    }

    static Mapped map(RequirementAnalysisResult result, ArtifactVersion version, Instant now) {
        List<ContractViolation> violations = new ArrayList<>();
        List<RequirementItem> items = new ArrayList<>();
        Set<String> itemIds = new HashSet<>();

        List<RequirementAnalysisResult.Item> source = result.items();
        for (int index = 0; index < source.size(); index++) {
            RequirementAnalysisResult.Item item = source.get(index);
            String pointer = "$.items[" + index + "]";
            if (!itemIds.add(item.itemId())) {
                violations.add(ContractViolation.of(pointer + ".itemId", "DUPLICATE_ITEM_ID", "条目编号重复：" + item.itemId()));
                continue;
            }
            RequirementItem.Kind kind = enumValue(RequirementItem.Kind.class, item.kind(), pointer + ".kind", "INVALID_ITEM_KIND", violations);
            RequirementItem.Source itemSource =
                    enumValue(RequirementItem.Source.class, item.source(), pointer + ".source", "INVALID_ITEM_SOURCE", violations);
            if (kind == null || itemSource == null) {
                continue;
            }
            RequirementItem.AcceptanceCriterion acceptance = item.acceptance() == null
                    ? null
                    : new RequirementItem.AcceptanceCriterion(
                            item.acceptance().description(),
                            item.acceptance().verifiable(),
                            item.acceptance().toBeRefined());
            items.add(new RequirementItem(
                    item.itemId(), kind, item.statement(), itemSource, acceptance, item.openQuestion(), item.blocksFreeze()));
        }

        Set<String> questionIds = new HashSet<>();
        List<ClarificationExchange> exchanges = new ArrayList<>();
        List<RequirementAnalysisResult.Question> questions = result.questions();
        for (int index = 0; index < questions.size(); index++) {
            RequirementAnalysisResult.Question question = questions.get(index);
            String pointer = "$.questions[" + index + "]";
            if (!questionIds.add(question.questionId())) {
                violations.add(ContractViolation.of(
                        pointer + ".questionId", "DUPLICATE_QUESTION_ID", "问题编号重复：" + question.questionId()));
                continue;
            }
            exchanges.add(new ClarificationExchange(
                    "EX-" + version + "-" + question.questionId(),
                    question.questionId(),
                    question.question(),
                    question.reason(),
                    question.options(),
                    question.impact(),
                    question.recommendation(),
                    question.allowsUndecided(),
                    null,
                    null,
                    now,
                    null));
        }

        if (!violations.isEmpty()) {
            return new Mapped(null, List.of(), List.copyOf(violations));
        }

        RequirementBaseline baseline = RequirementBaseline.candidate(version, items, now);
        if (exchanges.isEmpty() && !baseline.isFreezable()) {
            baseline.freezeReadiness().blockingReasons().forEach(reason -> violations.add(ContractViolation.of(
                    "$.items",
                    "FREEZE_PRECONDITION_NOT_MET",
                    "没有待回答问题但基线不满足冻结前置条件：" + reason)));
            return new Mapped(null, List.of(), List.copyOf(violations));
        }
        return new Mapped(baseline, List.copyOf(exchanges), List.of());
    }

    private static <E extends Enum<E>> E enumValue(
            Class<E> type, String value, String pointer, String code, List<ContractViolation> violations) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException | NullPointerException e) {
            violations.add(ContractViolation.of(pointer, code, "取值非法：" + value));
            return null;
        }
    }
}
