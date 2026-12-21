package io.throughline.workflow;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 测试驱动：自动维护期望版本与幂等键，并提供常用路径。
 */
final class WorkflowDriver {

    static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");
    static final WorkflowPolicy POLICY = WorkflowPolicy.defaults();
    static final String PROJECT_ID = "project-1";
    static final String TEMPLATE_VERSION = "TPL-v1.0";

    private static final AtomicInteger KEYS = new AtomicInteger();

    private final WorkflowInstance instance;
    private final WorkflowPolicy policy;

    private WorkflowDriver(WorkflowInstance instance, WorkflowPolicy policy) {
        this.instance = instance;
        this.policy = policy;
    }

    static WorkflowDriver started() {
        return started(POLICY);
    }

    static WorkflowDriver started(WorkflowPolicy policy) {
        return of(WorkflowInstance.start(PROJECT_ID, TEMPLATE_VERSION, ActorRole.SYSTEM, "cmd-start", NOW), policy);
    }

    static WorkflowDriver of(WorkflowInstance instance, WorkflowPolicy policy) {
        return new WorkflowDriver(instance, policy);
    }

    WorkflowInstance instance() {
        return instance;
    }

    WorkflowState state() {
        return instance.state();
    }

    long version() {
        return instance.version();
    }

    String nextKey() {
        return "cmd-" + KEYS.incrementAndGet();
    }

    void send(WorkflowCommandType type, ActorRole actor) {
        send(WorkflowCommand.plain(type, actor, instance.version(), nextKey(), NOW, null));
    }

    void send(WorkflowCommandType type, ActorRole actor, String reason) {
        send(WorkflowCommand.plain(type, actor, instance.version(), nextKey(), NOW, reason));
    }

    void send(WorkflowCommand command) {
        instance.apply(command, policy);
    }

    void confirmBaseline(ActorRole actor, FreezeReadiness readiness) {
        send(new WorkflowCommand.ConfirmBaseline(actor, instance.version(), nextKey(), NOW, null, "REQ-v1.0", readiness));
    }

    void consult(ActorRole actor, ConsultationTrigger trigger, String topic) {
        send(new WorkflowCommand.RequestExpertConsultation(
                actor, instance.version(), nextKey(), NOW, null, trigger, topic));
    }

    void acceptReview(ActorRole actor, AcceptanceReadiness readiness) {
        send(new WorkflowCommand.ReviewAccepted(actor, instance.version(), nextKey(), NOW, null, readiness));
    }

    void fail(ActorRole actor, String errorCode, String message) {
        send(new WorkflowCommand.FailWorkflow(actor, instance.version(), nextKey(), NOW, null, errorCode, message));
    }

    void export(ActorRole actor, String prdVersion) {
        send(new WorkflowCommand.ExportPrd(actor, instance.version(), nextKey(), NOW, null, prdVersion));
    }

    WorkflowDriver toWaitingBaselineConfirm() {
        send(WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM);
        send(WorkflowCommandType.SUBMIT_CLARIFICATION_ANSWERS, ActorRole.PROJECT_MEMBER);
        send(WorkflowCommandType.PROPOSE_BASELINE, ActorRole.SYSTEM);
        return this;
    }

    WorkflowDriver toDrafting() {
        toWaitingBaselineConfirm();
        confirmBaseline(ActorRole.PRODUCT_DECISION_MAKER, FreezeReadiness.ready());
        return this;
    }

    WorkflowDriver toTemplateValidating() {
        toDrafting();
        send(WorkflowCommandType.SUBMIT_PRD_DRAFT, ActorRole.SYSTEM);
        return this;
    }

    WorkflowDriver toReviewing() {
        toTemplateValidating();
        send(WorkflowCommandType.STRUCTURE_VALIDATION_PASSED, ActorRole.SYSTEM);
        return this;
    }

    WorkflowDriver toAcceptanceReady() {
        toReviewing();
        acceptReview(ActorRole.SYSTEM, AcceptanceReadiness.ready());
        return this;
    }

    WorkflowDriver toExported() {
        toAcceptanceReady();
        export(ActorRole.PRODUCT_DECISION_MAKER, "PRD-v1.0");
        return this;
    }
}