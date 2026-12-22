package io.throughline.application.contract;

import java.util.List;

/**
 * 契约校验结果。任何一条问题都会让当前 Agent 步骤失败并只重试该步骤（技术方案 §5.3）。
 */
public record ContractValidationResult(List<ContractViolation> violations) {

    public ContractValidationResult {
        violations = List.copyOf(violations);
    }

    public static ContractValidationResult ok() {
        return new ContractValidationResult(List.of());
    }

    public static ContractValidationResult failed(List<ContractViolation> violations) {
        return new ContractValidationResult(violations);
    }

    public boolean passed() {
        return violations.isEmpty();
    }

    public boolean hasCode(String code) {
        return violations.stream().anyMatch(violation -> violation.code().equals(code));
    }
}
