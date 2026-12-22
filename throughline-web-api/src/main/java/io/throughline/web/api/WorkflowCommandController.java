package io.throughline.web.api;

import io.throughline.application.command.ConsultationCommandService;
import io.throughline.application.command.DecisionCommandService;
import io.throughline.application.command.ExportCommandService;
import io.throughline.application.command.RequirementCommandService;
import io.throughline.application.security.Actor;
import io.throughline.web.api.dto.WorkflowRequests;
import io.throughline.web.api.dto.WorkflowResponses;
import io.throughline.web.api.query.WorkflowQueryService;
import io.throughline.web.api.security.ActorResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 业务动作命令接口（技术方案 §14.1）。
 *
 * <p>接口围绕业务动作设计，不提供通用的“让 Agent 继续聊”入口；
 * 身份来自请求头，所有写操作校验项目权限、幂等键与期望版本。
 */
@RestController
@RequestMapping("/api")
public class WorkflowCommandController {

    private final RequirementCommandService requirementCommands;
    private final ConsultationCommandService consultationCommands;
    private final DecisionCommandService decisionCommands;
    private final ExportCommandService exportCommands;
    private final WorkflowQueryService queries;
    private final ActorResolver actors;
    private final Clock clock;

    public WorkflowCommandController(
            RequirementCommandService requirementCommands,
            ConsultationCommandService consultationCommands,
            DecisionCommandService decisionCommands,
            ExportCommandService exportCommands,
            WorkflowQueryService queries,
            ActorResolver actors,
            Clock clock) {
        this.requirementCommands = requirementCommands;
        this.consultationCommands = consultationCommands;
        this.decisionCommands = decisionCommands;
        this.exportCommands = exportCommands;
        this.queries = queries;
        this.actors = actors;
        this.clock = clock;
    }

    /** 创建项目工作流并提交原始需求。 */
    @PostMapping("/projects/{projectId}/workflows")
    public ResponseEntity<WorkflowResponses.WorkflowSummary> createWorkflow(
            @PathVariable String projectId,
            @RequestBody WorkflowRequests.CreateWorkflow request,
            HttpServletRequest httpRequest) {
        Actor actor = actors.resolve(httpRequest);
        UUID workflowId = requirementCommands.startWorkflow(
                projectId,
                requireText(request.templateVersion(), "templateVersion"),
                requireText(request.rawRequirement(), "rawRequirement"),
                actor,
                requireText(request.idempotencyKey(), "idempotencyKey"),
                clock.instant());
        return ResponseEntity.status(HttpStatus.CREATED).body(queries.summary(workflowId));
    }

    /** 回答澄清问题。 */
    @PostMapping("/workflows/{workflowId}/clarifications/answers")
    public WorkflowResponses.WorkflowSummary answerClarifications(
            @PathVariable UUID workflowId,
            @RequestBody WorkflowRequests.AnswerClarifications request,
            HttpServletRequest httpRequest) {
        Actor actor = actors.resolve(httpRequest);
        requirementCommands.submitClarificationAnswers(
                workflowId,
                request.answers() == null ? Map.of() : request.answers(),
                actor,
                request.expectedVersion(),
                requireText(request.idempotencyKey(), "idempotencyKey"),
                clock.instant());
        return queries.summary(workflowId);
    }

    /** 要求继续修改需求基线。 */
    @PostMapping("/workflows/{workflowId}/baseline/revision-requests")
    public WorkflowResponses.WorkflowSummary requestBaselineRevision(
            @PathVariable UUID workflowId,
            @RequestBody WorkflowRequests.SimpleCommand request,
            HttpServletRequest httpRequest) {
        Actor actor = actors.resolve(httpRequest);
        requirementCommands.requestBaselineRevision(
                workflowId,
                actor,
                request.expectedVersion(),
                requireText(request.idempotencyKey(), "idempotencyKey"),
                clock.instant());
        return queries.summary(workflowId);
    }

    /** 确认冻结需求基线（高权限动作）。 */
    @PostMapping("/workflows/{workflowId}/baseline/confirmations")
    public WorkflowResponses.WorkflowSummary confirmBaseline(
            @PathVariable UUID workflowId,
            @RequestBody WorkflowRequests.SimpleCommand request,
            HttpServletRequest httpRequest) {
        Actor actor = actors.resolve(httpRequest);
        requirementCommands.confirmBaseline(
                workflowId,
                actor,
                request.expectedVersion(),
                requireText(request.idempotencyKey(), "idempotencyKey"),
                clock.instant());
        return queries.summary(workflowId);
    }

    /** 按需发起专家咨询。 */
    @PostMapping("/workflows/{workflowId}/consultations")
    public WorkflowResponses.WorkflowSummary requestConsultation(
            @PathVariable UUID workflowId,
            @RequestBody WorkflowRequests.RequestConsultation request,
            HttpServletRequest httpRequest) {
        Actor actor = actors.resolve(httpRequest);
        consultationCommands.requestOnDemandConsultation(
                workflowId,
                requireText(request.topic(), "topic"),
                requireText(request.question(), "question"),
                actor,
                request.expectedVersion(),
                requireText(request.idempotencyKey(), "idempotencyKey"),
                clock.instant());
        return queries.summary(workflowId);
    }

    /** 批准或拒绝一个待决策事项（高权限动作）。 */
    @PostMapping("/workflows/{workflowId}/decisions/{decisionId}")
    public WorkflowResponses.WorkflowSummary decide(
            @PathVariable UUID workflowId,
            @PathVariable String decisionId,
            @RequestBody WorkflowRequests.Decide request,
            HttpServletRequest httpRequest) {
        Actor actor = actors.resolve(httpRequest);
        decisionCommands.decide(
                workflowId,
                decisionId,
                request.approve(),
                actor,
                request.expectedVersion(),
                requireText(request.idempotencyKey(), "idempotencyKey"),
                clock.instant());
        return queries.summary(workflowId);
    }

    /** 确认验收并导出（高权限动作）；返回导出的 PRD 版本与两份导出文件的下载路径。 */
    @PostMapping("/workflows/{workflowId}/export")
    public Map<String, String> export(
            @PathVariable UUID workflowId,
            @RequestBody WorkflowRequests.SimpleCommand request,
            HttpServletRequest httpRequest) {
        Actor actor = actors.resolve(httpRequest);
        String prdVersion = exportCommands.export(
                workflowId,
                actor,
                request.expectedVersion(),
                requireText(request.idempotencyKey(), "idempotencyKey"),
                clock.instant());
        Map<String, String> response = new java.util.LinkedHashMap<>();
        response.put("exportedPrdVersion", prdVersion);
        response.put("prdDownloadPath", "/api/workflows/" + workflowId + "/export/prd");
        response.put("reviewSummaryDownloadPath", "/api/workflows/" + workflowId + "/export/review-summary");
        return response;
    }

    private static String requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
        return value;
    }
}
