package io.throughline.application.fake;

import io.throughline.application.agent.AgentRawResponse;
import io.throughline.application.agent.AgentTask;
import io.throughline.artifact.AgentRun;

/**
 * 一次假 Agent 调用记录：用于断言输入包隔离与重试次数。
 *
 * @param role     Agent 角色
 * @param stepKey  步骤键
 * @param task     任务描述
 * @param input    实际传入的输入包
 * @param response 返回的原始响应，失败时为空
 * @param failure  失败说明，成功时为空
 */
public record RecordedInvocation(
        AgentRun.Role role,
        String stepKey,
        AgentTask task,
        Object input,
        AgentRawResponse response,
        String failure) {
}
