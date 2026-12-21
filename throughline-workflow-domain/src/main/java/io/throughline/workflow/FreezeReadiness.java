package io.throughline.workflow;

import java.util.ArrayList;
import java.util.List;

/**
 * 需求基线冻结前置条件检查结果，对应技术方案 §7.2。
 *
 * <p>工作流领域只做门禁判断；条目级事实由产物领域（M2）计算后传入。
 *
 * @param openBlockingQuestions               未解决的阻塞级需求问题数量
 * @param requirementsWithoutAcceptance       缺少可验证验收条件且未标记为待细化的功能需求数量
 * @param scopeRecorded                       范围是否已记录
 * @param nonGoalsRecorded                    非目标是否已记录
 * @param confirmedAndInferredDistinguishable 用户确认内容与推测内容是否可区分
 */
public record FreezeReadiness(
        int openBlockingQuestions,
        int requirementsWithoutAcceptance,
        boolean scopeRecorded,
        boolean nonGoalsRecorded,
        boolean confirmedAndInferredDistinguishable) {

    public FreezeReadiness {
        if (openBlockingQuestions < 0 || requirementsWithoutAcceptance < 0) {
            throw new IllegalArgumentException("计数不能为负数");
        }
    }

    /** 阻塞冻结的原因；为空表示可以冻结。 */
    public List<String> blockingReasons() {
        List<String> reasons = new ArrayList<>();
        if (openBlockingQuestions > 0) {
            reasons.add("存在未解决的阻塞级需求问题：" + openBlockingQuestions);
        }
        if (requirementsWithoutAcceptance > 0) {
            reasons.add("存在缺少可验证验收条件且未标记待细化的功能需求：" + requirementsWithoutAcceptance);
        }
        if (!scopeRecorded) {
            reasons.add("范围未记录");
        }
        if (!nonGoalsRecorded) {
            reasons.add("非目标未记录");
        }
        if (!confirmedAndInferredDistinguishable) {
            reasons.add("用户确认内容与推测内容无法区分");
        }
        return List.copyOf(reasons);
    }

    public boolean isReady() {
        return blockingReasons().isEmpty();
    }

    public static FreezeReadiness ready() {
        return new FreezeReadiness(0, 0, true, true, true);
    }
}