package io.throughline.springai.tools;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.throughline.application.contract.ContractViolation;
import io.throughline.application.contract.JsonSchemaValidator;
import io.throughline.application.security.PermissionDeniedException;
import io.throughline.application.security.ProjectPermissionChecker;
import io.throughline.artifact.ContentHash;
import io.throughline.springai.observation.AiObservationRecorder;
import io.throughline.workflow.ActorRole;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 只读工具网关：白名单 → 项目权限 → 限流 → 参数 JSON Schema 校验 → 执行 → 审计与指标。
 *
 * <p>工具返回与错误都落审计（含拒绝、限流与参数不合法）；工具只能只读访问需求基线、模板、
 * PRD 章节、评审状态与知识检索，无法冻结基线或写入正式 PRD（技术方案 §10.3）。
 */
public final class ReadOnlyToolGateway {

    public static final String OUTCOME_SUCCEEDED = "SUCCEEDED";
    public static final String OUTCOME_NOT_ALLOWED = "NOT_ALLOWED";
    public static final String OUTCOME_DENIED = "DENIED";
    public static final String OUTCOME_INVALID_ARGUMENTS = "INVALID_ARGUMENTS";
    public static final String OUTCOME_RATE_LIMITED = "RATE_LIMITED";
    public static final String OUTCOME_FAILED = "FAILED";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ReadOnlyToolCatalog catalog;
    private final ProjectPermissionChecker permissions;
    private final ToolRateLimiter rateLimiter;
    private final ToolCallAuditRepository auditRepository;
    private final AiObservationRecorder observations;
    private final Clock clock;
    private final JsonSchemaValidator schemaValidator = new JsonSchemaValidator();

    public ReadOnlyToolGateway(
            ReadOnlyToolCatalog catalog,
            ProjectPermissionChecker permissions,
            ToolRateLimiter rateLimiter,
            ToolCallAuditRepository auditRepository,
            AiObservationRecorder observations,
            Clock clock) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.permissions = Objects.requireNonNull(permissions, "permissions");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter");
        this.auditRepository = Objects.requireNonNull(auditRepository, "auditRepository");
        this.observations = Objects.requireNonNull(observations, "observations");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** 执行一次只读工具调用；任何拒绝或失败都抛出带确定性编码的 {@link ToolException}。 */
    public JsonNode execute(ToolCallContext context, String toolName, JsonNode arguments) {
        Objects.requireNonNull(context, "context");
        long started = System.nanoTime();
        String normalizedName = toolName == null || toolName.isBlank() ? "unknown" : toolName;
        ToolDefinition definition = catalog.find(normalizedName).orElse(null);
        if (definition == null) {
            throw reject(
                    context, normalizedName, arguments, OUTCOME_NOT_ALLOWED,
                    new ToolException("TOOL_NOT_ALLOWED", "工具不在只读白名单：" + normalizedName), started);
        }
        try {
            permissions.requireRole(
                    context.projectId(), context.actorId(), ActorRole.PROJECT_MEMBER, ActorRole.PRODUCT_DECISION_MAKER);
        } catch (PermissionDeniedException e) {
            throw reject(
                    context, normalizedName, arguments, OUTCOME_DENIED,
                    new ToolException("PERMISSION_DENIED", "无权在项目 " + context.projectId() + " 调用工具"), started);
        }
        if (!rateLimiter.tryAcquire(context.actorId(), normalizedName)) {
            throw reject(
                    context, normalizedName, arguments, OUTCOME_RATE_LIMITED,
                    new ToolException("RATE_LIMITED", "工具调用过于频繁，请稍后重试"), started);
        }
        if (arguments != null && !arguments.isNull() && !arguments.isObject()) {
            throw reject(
                    context, normalizedName, arguments, OUTCOME_INVALID_ARGUMENTS,
                    new ToolException("INVALID_ARGUMENTS", "工具参数必须是 JSON 对象"), started);
        }
        ObjectNode args = arguments == null || arguments.isNull()
                ? MAPPER.createObjectNode()
                : (ObjectNode) arguments.deepCopy();
        List<ContractViolation> violations = schemaValidator.validate(definition.inputSchema(), args);
        if (!violations.isEmpty()) {
            String detail = violations.stream()
                    .map(violation -> violation.pointer() + " " + violation.code())
                    .collect(Collectors.joining("; "));
            throw reject(
                    context, normalizedName, args, OUTCOME_INVALID_ARGUMENTS,
                    new ToolException("INVALID_ARGUMENTS", "工具参数不合法：" + detail), started);
        }
        try {
            JsonNode result = definition.handler().handle(context, args);
            finish(context, normalizedName, args, OUTCOME_SUCCEEDED, null, started);
            return result;
        } catch (ToolException e) {
            String outcome = "INVALID_ARGUMENTS".equals(e.code()) ? OUTCOME_INVALID_ARGUMENTS : OUTCOME_FAILED;
            finish(context, normalizedName, args, outcome, e.code(), started);
            throw e;
        } catch (RuntimeException e) {
            finish(context, normalizedName, args, OUTCOME_FAILED, "EXECUTION_FAILED", started);
            throw new ToolException("EXECUTION_FAILED", "工具执行失败：" + normalizedName);
        }
    }

    private ToolException reject(
            ToolCallContext context,
            String toolName,
            JsonNode arguments,
            String outcome,
            ToolException error,
            long started) {
        finish(context, toolName, arguments, outcome, error.code(), started);
        return error;
    }

    private void finish(
            ToolCallContext context,
            String toolName,
            JsonNode arguments,
            String outcome,
            String errorCode,
            long started) {
        long elapsedNanos = System.nanoTime() - started;
        auditRepository.record(new ToolCallAudit(
                context.actorId(),
                context.actorRole(),
                context.projectId(),
                toolName,
                digest(arguments),
                outcome,
                errorCode,
                Math.max(0, elapsedNanos / 1_000_000),
                clock.instant()));
        observations.recordToolCall(
                new AiObservationRecorder.ToolCallMetric(toolName, outcome, elapsedNanos));
    }

    private static String digest(JsonNode arguments) {
        try {
            String json = arguments == null || arguments.isNull() ? "{}" : MAPPER.writeValueAsString(arguments);
            return ContentHash.of(json).hex();
        } catch (JsonProcessingException e) {
            return ContentHash.of("{}").hex();
        }
    }
}
