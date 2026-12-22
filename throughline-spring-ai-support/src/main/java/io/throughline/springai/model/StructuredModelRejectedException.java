package io.throughline.springai.model;

import io.throughline.application.contract.ContractRef;
import io.throughline.application.contract.ContractViolation;
import java.util.List;
import java.util.Objects;

/**
 * 直连模型输出未通过契约校验：只拒绝本次结果，不改变任何领域状态。
 */
public final class StructuredModelRejectedException extends RuntimeException {

    private final ContractRef contract;
    private final List<ContractViolation> violations;

    public StructuredModelRejectedException(ContractRef contract, List<ContractViolation> violations) {
        super("模型输出未通过契约 " + contract + " 校验：" + violations);
        this.contract = Objects.requireNonNull(contract, "contract");
        this.violations = List.copyOf(Objects.requireNonNull(violations, "violations"));
    }

    public ContractRef contract() {
        return contract;
    }

    public List<ContractViolation> violations() {
        return violations;
    }
}
