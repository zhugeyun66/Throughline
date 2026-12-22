package io.throughline.application.contract;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 版本化输出契约校验（技术方案 §5.3）。
 *
 * <p>校验顺序：契约版本是否受支持 → 载荷是否为 JSON → JSON Schema 结构校验 → 声明的契约版本是否一致。
 * 结构校验之外的业务约束（编号唯一、引用有效、与冻结需求是否一致等）由各步骤的语义校验补充。
 *
 * <p>任何一条问题都只会让当前 Agent 步骤失败并重试，不会推进工作流。
 */
public final class ContractValidator {

    private final ContractRegistry registry;
    private final JsonSchemaValidator schemaValidator = new JsonSchemaValidator();
    private final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    public ContractValidator() {
        this(new ContractRegistry());
    }

    public ContractValidator(ContractRegistry registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    /** 校验原始 JSON 载荷。 */
    public ContractValidationResult validate(ContractRef contract, String payload) {
        Objects.requireNonNull(contract, "contract");
        List<ContractViolation> violations = new ArrayList<>();

        if (payload == null || payload.isBlank()) {
            violations.add(ContractViolation.of("$", "EMPTY_PAYLOAD", "Agent 返回空载荷"));
            return ContractValidationResult.failed(violations);
        }
        JsonNode schema = registry.schema(contract).orElse(null);
        if (schema == null) {
            violations.add(ContractViolation.of(
                    "$", "CONTRACT_VERSION_UNSUPPORTED", "不支持的契约版本：" + contract));
            return ContractValidationResult.failed(violations);
        }

        JsonNode instance;
        try {
            instance = mapper.readTree(payload);
        } catch (Exception e) {
            violations.add(ContractViolation.of("$", "PAYLOAD_NOT_JSON", "载荷不是合法 JSON：" + e.getMessage()));
            return ContractValidationResult.failed(violations);
        }

        violations.addAll(schemaValidator.validate(schema, instance));

        JsonNode declaredVersion = instance.get("contractVersion");
        if (declaredVersion != null && declaredVersion.isTextual()
                && !contract.version().equals(declaredVersion.asText())) {
            violations.add(ContractViolation.of(
                    "$.contractVersion",
                    "CONTRACT_VERSION_MISMATCH",
                    "载荷声明的契约版本 " + declaredVersion.asText() + " 与要求版本 " + contract.version() + " 不一致"));
        }
        return violations.isEmpty() ? ContractValidationResult.ok() : ContractValidationResult.failed(violations);
    }

    /** 校验响应声明的契约标识与版本是否与要求一致。 */
    public ContractValidationResult validateDeclaration(ContractRef contract, String contractId, String contractVersion) {
        List<ContractViolation> violations = new ArrayList<>();
        if (!contract.contractId().equals(contractId) || !contract.version().equals(contractVersion)) {
            violations.add(ContractViolation.of(
                    "$",
                    "CONTRACT_DECLARATION_MISMATCH",
                    "响应声明的契约 " + contractId + ":" + contractVersion + " 与要求 " + contract + " 不一致"));
        }
        return violations.isEmpty() ? ContractValidationResult.ok() : ContractValidationResult.failed(violations);
    }

    /** 把已通过校验的载荷映射为契约记录；映射失败时抛出 {@link IllegalArgumentException}。 */
    public <T> T parse(ContractRef contract, String payload, Class<T> type) {
        Objects.requireNonNull(contract, "contract");
        Objects.requireNonNull(type, "type");
        try {
            return mapper.readValue(payload, type);
        } catch (Exception e) {
            throw new IllegalArgumentException("契约 " + contract + " 载荷无法映射为 " + type.getSimpleName(), e);
        }
    }
}
