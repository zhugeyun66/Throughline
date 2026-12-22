package io.throughline.application.step;

import io.throughline.application.agent.AgentRawResponse;
import io.throughline.application.agent.AgentTask;
import io.throughline.application.contract.ContractRef;
import io.throughline.application.contract.ContractViolation;
import java.util.List;
import java.util.function.Function;

/**
 * Agent 步骤执行器：调用端口、校验契约、有限重试。
 *
 * <p>执行器不接触工作流状态：校验不合格、超时或传输错误只影响当前步骤，
 * 不会推进工作流，也不会写入正式产物（技术方案 §5.3）。
 */
public interface AgentStepExecutor {

    /**
     * 执行一个 Agent 步骤。
     *
     * @param task          任务描述
     * @param contract      输出契约
     * @param type          契约记录类型
     * @param invocation    端口调用，参数为当前尝试的任务
     * @param semanticCheck 语义校验，可为空
     */
    <T> StepOutcome<T> execute(
            AgentTask task,
            ContractRef contract,
            Class<T> type,
            Function<AgentTask, AgentRawResponse> invocation,
            Function<T, List<ContractViolation>> semanticCheck);
}
