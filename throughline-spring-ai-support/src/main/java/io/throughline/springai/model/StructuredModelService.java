package io.throughline.springai.model;

import io.throughline.application.contract.ContractRef;
import io.throughline.springai.observation.AiObservationRecorder;
import java.util.List;
import java.util.Objects;

/**
 * 直连模型结构化输出服务（技术方案 §10.4）。
 *
 * <p>模型调用经过 Spring AI ChatClient 与 Advisor；返回的原始文本必须通过平台版本化契约
 * {@code ContractValidator}（JSON Schema + 契约版本）校验，失败只拒绝本次结果，
 * 不改动任何产物或工作流状态。直连模型结果仅作辅助，不替代固定事实文档。
 */
public final class StructuredModelService {

    private final StructuredModelGateway gateway;
    private final io.throughline.application.contract.ContractValidator validator;
    private final AiObservationRecorder observations;

    public StructuredModelService(
            StructuredModelGateway gateway,
            io.throughline.application.contract.ContractValidator validator,
            AiObservationRecorder observations) {
        this.gateway = Objects.requireNonNull(gateway, "gateway");
        this.validator = Objects.requireNonNull(validator, "validator");
        this.observations = Objects.requireNonNull(observations, "observations");
    }

    /** 调用直连模型并校验结构化输出。 */
    public StructuredModelResult complete(StructuredModelRequest request) {
        Objects.requireNonNull(request, "request");
        var invocation = gateway.invoke(request);
        ContractRef contract = request.contract();
        var validation = validator.validate(contract, invocation.rawText());
        if (!validation.passed()) {
            List<String> codes = validation.violations().stream()
                    .map(violation -> violation.code())
                    .distinct()
                    .toList();
            observations.recordModelValidation(contract.contractId(), contract.version(), false, codes);
            throw new StructuredModelRejectedException(contract, validation.violations());
        }
        observations.recordModelValidation(contract.contractId(), contract.version(), true, List.of());
        return new StructuredModelResult(
                invocation.rawText(),
                contract,
                invocation.model(),
                invocation.promptTokens(),
                invocation.completionTokens(),
                invocation.estimatedCost(),
                invocation.references());
    }
}
