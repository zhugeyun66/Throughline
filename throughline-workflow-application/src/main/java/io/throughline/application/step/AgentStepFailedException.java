package io.throughline.application.step;

import io.throughline.application.contract.ContractViolation;
import java.util.List;

/**
 * Agent 步骤失败：本次处理不推进工作流，任务回到可重新领取状态。
 *
 * <p>可恢复错误（契约不合格、超时、传输错误）由 Worker 重新领取；
 * 不可恢复错误由步骤处理器显式提交 {@code FAIL_WORKFLOW}。
 */
public final class AgentStepFailedException extends RuntimeException {

    private final String errorCode;
    private final List<ContractViolation> violations;

    public AgentStepFailedException(String errorCode, String message, List<ContractViolation> violations) {
        super(message);
        this.errorCode = errorCode;
        this.violations = violations == null ? List.of() : List.copyOf(violations);
    }

    public String errorCode() {
        return errorCode;
    }

    public List<ContractViolation> violations() {
        return violations;
    }
}
