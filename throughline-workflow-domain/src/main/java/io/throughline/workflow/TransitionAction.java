package io.throughline.workflow;

/**
 * 迁移后置动作：更新循环计数、绑定版本或记录失败/取消信息。
 *
 * <p>动作只修改聚合内部状态，不改变工作流状态本身。
 */
@FunctionalInterface
public interface TransitionAction {

    void apply(TransitionContext context);
}