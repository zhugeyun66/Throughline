package io.throughline.application.task;

/**
 * 后台任务执行端口：由 Outbox Worker 桥接调用。
 *
 * <p>实现必须幂等：同一任务被重复投递时不得重复推进工作流或重复写入产物。
 * 抛出运行时异常表示本次处理失败，任务回到可重新领取状态。
 */
public interface AgentTaskExecutor {

    void execute(AgentTaskPayload payload);
}
