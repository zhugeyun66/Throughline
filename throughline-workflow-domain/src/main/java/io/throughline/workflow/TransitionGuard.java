package io.throughline.workflow;

/**
 * 迁移前置守卫：校验通过才允许迁移，否则返回拒绝结果。
 */
@FunctionalInterface
public interface TransitionGuard {

    GuardDecision evaluate(TransitionContext context);
}