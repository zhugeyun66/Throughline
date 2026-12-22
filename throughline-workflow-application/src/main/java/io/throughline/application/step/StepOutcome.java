package io.throughline.application.step;

import io.throughline.application.agent.AgentRawResponse;
import io.throughline.application.contract.ContractViolation;
import java.util.List;

/**
 * 一次 Agent 步骤的执行结果。
 *
 * <p>只有 {@link Status#SUCCEEDED} 才会形成候选产物并推进工作流；
 * 其余状态都不改变工作流状态，由当前步骤重试或由 Worker 重新领取任务（技术方案 §5.3、§12）。
 *
 * @param status       结果状态
 * @param value        校验通过的契约结果
 * @param violations   契约或语义校验问题
 * @param attempts     实际尝试次数
 * @param rawResponse  最后一次原始响应
 * @param errorCode    错误编码
 * @param errorMessage 错误说明
 */
public record StepOutcome<T>(
        Status status,
        T value,
        List<ContractViolation> violations,
        int attempts,
        AgentRawResponse rawResponse,
        String errorCode,
        String errorMessage) {

    /** 步骤结果状态。 */
    public enum Status {
        /** 契约与语义校验通过。 */
        SUCCEEDED,
        /** 契约或语义校验不合格。 */
        CONTRACT_INVALID,
        /** 调用超时。 */
        TIMED_OUT,
        /** 调用被取消。 */
        CANCELLED,
        /** 传输或外部服务错误。 */
        TRANSPORT_ERROR,
        /** 不可恢复错误，重试无意义。 */
        UNRECOVERABLE,
        /** 已导出交接包，等待人工导入结果。 */
        MANUAL_REQUIRED
    }

    public StepOutcome {
        violations = violations == null ? List.of() : List.copyOf(violations);
    }

    public boolean succeeded() {
        return status == Status.SUCCEEDED;
    }

    /** 可读摘要，用于 AgentRun 记录与失败信息。 */
    public String describe() {
        if (succeeded()) {
            return "成功，尝试 " + attempts + " 次";
        }
        if (!violations.isEmpty()) {
            return "契约不合格（尝试 " + attempts + " 次）：" + violations;
        }
        return status + "（尝试 " + attempts + " 次）：" + errorMessage;
    }
}
