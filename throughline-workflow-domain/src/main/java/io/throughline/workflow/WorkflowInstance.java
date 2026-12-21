package io.throughline.workflow;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * 工作流实例聚合：当前状态、绑定版本、循环计数、乐观锁版本以及失败/取消信息。
 *
 * <p>状态迁移只能通过 {@link #apply} 触发，迁移规则来自 {@link WorkflowTransition}。
 * 所有自动循环都有计数与上限（{@link WorkflowPolicy}），无法收敛时进入人工决策状态，不允许静默通过。
 *
 * <p>模板版本在创建时快照，整个流程内不可变：没有任何命令可以修改它，循环计数也不会因模板变化而重置。
 */
public final class WorkflowInstance {

    private final UUID id;
    private final String projectId;
    private final String templateVersion;
    private final List<WorkflowEvent> pendingEvents = new ArrayList<>();

    private WorkflowState state;
    private long version;
    private int autoRevisionRounds;
    private int autoConsultations;
    private int onDemandConsultations;
    private int draftFixAttempts;
    private int revisionFixAttempts;
    private int automaticFailureRetries;
    private String boundBaselineVersion;
    private WorkflowState failedFromState;
    private String failureCode;
    private String failureMessage;
    private String cancelReason;
    private String exportedPrdVersion;
    private String lastIdempotencyKey;
    private long lastEventSequence;

    private WorkflowInstance(UUID id, String projectId, String templateVersion, WorkflowState state) {
        this.id = Objects.requireNonNull(id, "id");
        this.projectId = requireText(projectId, "projectId");
        this.templateVersion = requireText(templateVersion, "templateVersion");
        this.state = Objects.requireNonNull(state, "state");
    }

    /** 创建工作流：进入需求澄清状态，并快照项目当前的模板版本。 */
    public static WorkflowInstance start(
            String projectId, String templateVersion, ActorRole actor, String idempotencyKey, Instant now) {
        WorkflowInstance instance =
                new WorkflowInstance(UUID.randomUUID(), projectId, templateVersion, WorkflowState.REQUIREMENT_CLARIFYING);
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(now, "now");
        instance.lastIdempotencyKey = requireText(idempotencyKey, "idempotencyKey");
        instance.appendEvent(
                WorkflowEventType.WORKFLOW_STARTED,
                null,
                instance.state,
                null,
                actor,
                idempotencyKey,
                null,
                null,
                now);
        return instance;
    }

    /** 从快照重建聚合：用于服务重启、Worker 切换或从数据库读取。 */
    public static WorkflowInstance rehydrate(WorkflowSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        WorkflowInstance instance = new WorkflowInstance(
                snapshot.id(), snapshot.projectId(), snapshot.templateVersion(), snapshot.state());
        instance.version = snapshot.version();
        instance.autoRevisionRounds = snapshot.autoRevisionRounds();
        instance.autoConsultations = snapshot.autoConsultations();
        instance.onDemandConsultations = snapshot.onDemandConsultations();
        instance.draftFixAttempts = snapshot.draftFixAttempts();
        instance.revisionFixAttempts = snapshot.revisionFixAttempts();
        instance.automaticFailureRetries = snapshot.automaticFailureRetries();
        instance.boundBaselineVersion = snapshot.boundBaselineVersion();
        instance.failedFromState = snapshot.failedFromState();
        instance.failureCode = snapshot.failureCode();
        instance.failureMessage = snapshot.failureMessage();
        instance.cancelReason = snapshot.cancelReason();
        instance.exportedPrdVersion = snapshot.exportedPrdVersion();
        instance.lastIdempotencyKey = snapshot.lastIdempotencyKey();
        instance.lastEventSequence = snapshot.lastEventSequence();
        return instance;
    }

    /**
     * 应用命令并执行状态迁移。
     *
     * <p>处理顺序：幂等重放 → 乐观锁版本 → 迁移查找 → 角色 → 守卫 → 后置动作 → 状态与版本。
     * 任何一步失败都不会改变状态、版本和事件。
     */
    public void apply(WorkflowCommand command, WorkflowPolicy policy) {
        Objects.requireNonNull(command, "command");
        Objects.requireNonNull(policy, "policy");

        if (command.idempotencyKey().equals(lastIdempotencyKey)) {
            return;
        }
        if (command.expectedVersion() != version) {
            throw new VersionConflictException(id, version, command.expectedVersion());
        }

        WorkflowTransition transition = WorkflowTransition.find(command.type(), state)
                .orElseThrow(() -> new IllegalTransitionException(id, state, command.type()));
        if (!transition.allowedRoles().contains(command.actor())) {
            throw new UnauthorizedTransitionException(
                    id, state, command.type(), command.actor(), transition.allowedRoles());
        }

        TransitionContext context = new TransitionContext(this, command, policy);
        String manualOverrideCode = evaluateGuards(transition, context);
        WorkflowState target = transition.resolveTarget(this);
        transition.actions().forEach(action -> action.apply(context));

        WorkflowState previous = state;
        state = target;
        version++;
        lastIdempotencyKey = command.idempotencyKey();
        appendEvent(
                WorkflowEventType.STATE_TRANSITIONED,
                previous,
                target,
                command.type(),
                command.actor(),
                command.idempotencyKey(),
                command.reason(),
                manualOverrideCode,
                command.issuedAt());
    }

    /** 取走尚未持久化的领域事件。 */
    public List<WorkflowEvent> drainEvents() {
        List<WorkflowEvent> drained = List.copyOf(pendingEvents);
        pendingEvents.clear();
        return drained;
    }

    public WorkflowSnapshot snapshot() {
        return new WorkflowSnapshot(
                id,
                projectId,
                templateVersion,
                state,
                version,
                autoRevisionRounds,
                autoConsultations,
                onDemandConsultations,
                draftFixAttempts,
                revisionFixAttempts,
                automaticFailureRetries,
                boundBaselineVersion,
                failedFromState,
                failureCode,
                failureMessage,
                cancelReason,
                exportedPrdVersion,
                lastIdempotencyKey,
                lastEventSequence);
    }

    public UUID id() {
        return id;
    }

    public String projectId() {
        return projectId;
    }

    /** 创建时快照的模板版本，整个流程内不可变。 */
    public String templateVersion() {
        return templateVersion;
    }

    public WorkflowState state() {
        return state;
    }

    public long version() {
        return version;
    }

    public int autoRevisionRounds() {
        return autoRevisionRounds;
    }

    public int autoConsultations() {
        return autoConsultations;
    }

    public int onDemandConsultations() {
        return onDemandConsultations;
    }

    public int draftFixAttempts() {
        return draftFixAttempts;
    }

    public int revisionFixAttempts() {
        return revisionFixAttempts;
    }

    /** 系统自动发起的失败重试次数；人工重试不计入。 */
    public int automaticFailureRetries() {
        return automaticFailureRetries;
    }

    public String boundBaselineVersion() {
        return boundBaselineVersion;
    }

    public WorkflowState failedFromState() {
        return failedFromState;
    }

    public String failureCode() {
        return failureCode;
    }

    public String failureMessage() {
        return failureMessage;
    }

    public String cancelReason() {
        return cancelReason;
    }

    public String exportedPrdVersion() {
        return exportedPrdVersion;
    }

    public String lastIdempotencyKey() {
        return lastIdempotencyKey;
    }

    public long lastEventSequence() {
        return lastEventSequence;
    }

    // 以下方法只供 WorkflowActions 在同包内调用，外部不能直接修改聚合状态。

    void bindBaseline(String baselineVersion) {
        this.boundBaselineVersion = requireText(baselineVersion, "baselineVersion");
        this.autoRevisionRounds = 0;
        this.autoConsultations = 0;
        this.onDemandConsultations = 0;
        this.draftFixAttempts = 0;
        this.revisionFixAttempts = 0;
        this.automaticFailureRetries = 0;
    }

    void incrementAutoRevisionRounds() {
        autoRevisionRounds++;
    }

    void incrementAutoConsultations() {
        autoConsultations++;
    }

    void incrementOnDemandConsultations() {
        onDemandConsultations++;
    }

    void incrementDraftFixAttempts() {
        draftFixAttempts++;
    }

    void incrementRevisionFixAttempts() {
        revisionFixAttempts++;
    }

    void incrementAutomaticFailureRetries() {
        automaticFailureRetries++;
    }

    void resetDraftFixAttempts() {
        draftFixAttempts = 0;
    }

    void resetRevisionFixAttempts() {
        revisionFixAttempts = 0;
    }

    void recordFailure(String errorCode, String message) {
        this.failedFromState = state;
        this.failureCode = requireText(errorCode, "errorCode");
        this.failureMessage = requireText(message, "message");
    }

    void clearFailure() {
        this.failedFromState = null;
        this.failureCode = null;
        this.failureMessage = null;
    }

    void recordExport(String prdVersion) {
        this.exportedPrdVersion = requireText(prdVersion, "prdVersion");
    }

    void recordCancel(String reason) {
        this.cancelReason = requireText(reason, "reason");
    }

    private String evaluateGuards(WorkflowTransition transition, TransitionContext context) {
        String manualOverrideCode = null;
        for (TransitionGuard guard : transition.guards()) {
            GuardDecision decision = guard.evaluate(context);
            if (decision.allowed()) {
                continue;
            }
            if (decision.overridableByHuman() && context.command().actor().isHuman()) {
                manualOverrideCode = decision.code();
                continue;
            }
            throw new GuardViolationException(id, state, context.command().type(), decision.code(), decision.message());
        }
        return manualOverrideCode;
    }

    private void appendEvent(
            WorkflowEventType type,
            WorkflowState from,
            WorkflowState to,
            WorkflowCommandType command,
            ActorRole actor,
            String idempotencyKey,
            String reason,
            String manualOverrideCode,
            Instant occurredAt) {
        lastEventSequence++;
        pendingEvents.add(new WorkflowEvent(
                lastEventSequence,
                id,
                type,
                from,
                to,
                command,
                actor,
                idempotencyKey,
                reason,
                manualOverrideCode,
                version,
                occurredAt));
    }

    private static String requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
        return value;
    }
}