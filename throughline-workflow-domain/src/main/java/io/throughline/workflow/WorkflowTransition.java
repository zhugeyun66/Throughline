package io.throughline.workflow;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 状态迁移定义表：每条迁移声明触发命令、来源状态、目标状态、允许角色、前置守卫和后置动作（技术方案 §6.1）。
 *
 * <p>来源状态为 {@code null} 表示通配：任意非终态，且不在 {@code excludedSources} 中。
 * 目标状态为 {@code null} 表示由实例决定（失败重试回到失败来源状态）。
 */
public enum WorkflowTransition {

    CLARIFICATION_REQUESTED(
            WorkflowCommandType.REQUEST_CLARIFICATION,
            WorkflowState.REQUIREMENT_CLARIFYING,
            WorkflowState.WAITING_USER_CLARIFICATION,
            roleSet(ActorRole.SYSTEM)),

    CLARIFICATION_ANSWERED(
            WorkflowCommandType.SUBMIT_CLARIFICATION_ANSWERS,
            WorkflowState.WAITING_USER_CLARIFICATION,
            WorkflowState.REQUIREMENT_CLARIFYING,
            roleSet(ActorRole.PROJECT_MEMBER, ActorRole.PRODUCT_DECISION_MAKER)),

    BASELINE_PROPOSED(
            WorkflowCommandType.PROPOSE_BASELINE,
            WorkflowState.REQUIREMENT_CLARIFYING,
            WorkflowState.WAITING_BASELINE_CONFIRM,
            roleSet(ActorRole.SYSTEM, ActorRole.PROJECT_MEMBER, ActorRole.PRODUCT_DECISION_MAKER)),

    BASELINE_REVISION_REQUESTED(
            WorkflowCommandType.REQUEST_BASELINE_REVISION,
            WorkflowState.WAITING_BASELINE_CONFIRM,
            WorkflowState.REQUIREMENT_CLARIFYING,
            roleSet(ActorRole.PROJECT_MEMBER, ActorRole.PRODUCT_DECISION_MAKER)),

    BASELINE_CONFIRMED(
            WorkflowCommandType.CONFIRM_BASELINE,
            WorkflowState.WAITING_BASELINE_CONFIRM,
            WorkflowState.PRD_DRAFTING,
            roleSet(ActorRole.PRODUCT_DECISION_MAKER),
            guardList(WorkflowGuards.freezeReady()),
            actionList(WorkflowActions.bindBaseline())),

    EXPERT_CONSULTATION_REQUESTED(
            WorkflowCommandType.REQUEST_EXPERT_CONSULTATION,
            WorkflowState.PRD_DRAFTING,
            WorkflowState.EXPERT_CONSULTING,
            roleSet(ActorRole.SYSTEM, ActorRole.PROJECT_MEMBER, ActorRole.PRODUCT_DECISION_MAKER),
            guardList(WorkflowGuards.consultationTriggerMatchesActor(), WorkflowGuards.consultationBudgetAvailable()),
            actionList(WorkflowActions.countConsultation())),

    EXPERT_CONSULTATION_COMPLETED(
            WorkflowCommandType.COMPLETE_EXPERT_CONSULTATION,
            WorkflowState.EXPERT_CONSULTING,
            WorkflowState.PRD_DRAFTING,
            roleSet(ActorRole.SYSTEM)),

    EXPERT_RAISED_USER_DECISION(
            WorkflowCommandType.RAISE_USER_DECISION,
            WorkflowState.EXPERT_CONSULTING,
            WorkflowState.WAITING_USER_DECISION,
            roleSet(ActorRole.SYSTEM)),

    PRD_DRAFT_SUBMITTED(
            WorkflowCommandType.SUBMIT_PRD_DRAFT,
            WorkflowState.PRD_DRAFTING,
            WorkflowState.TEMPLATE_VALIDATING,
            roleSet(ActorRole.SYSTEM)),

    DRAFT_RETURNED_FOR_STRUCTURE_FIX(
            WorkflowCommandType.RETURN_DRAFT_FOR_STRUCTURE_FIX,
            WorkflowState.TEMPLATE_VALIDATING,
            WorkflowState.PRD_DRAFTING,
            roleSet(ActorRole.SYSTEM, ActorRole.PROJECT_MEMBER, ActorRole.PRODUCT_DECISION_MAKER),
            guardList(WorkflowGuards.draftFixAttemptsAvailable()),
            actionList(WorkflowActions.countDraftFixAttempt())),

    REVISION_RETURNED_FOR_STRUCTURE_FIX(
            WorkflowCommandType.RETURN_REVISION_FOR_STRUCTURE_FIX,
            WorkflowState.TEMPLATE_VALIDATING,
            WorkflowState.PRD_REVISING,
            roleSet(ActorRole.SYSTEM, ActorRole.PROJECT_MEMBER, ActorRole.PRODUCT_DECISION_MAKER),
            guardList(WorkflowGuards.revisionFixAttemptsAvailable()),
            actionList(WorkflowActions.countRevisionFixAttempt())),

    STRUCTURE_VALIDATION_SUCCEEDED(
            WorkflowCommandType.STRUCTURE_VALIDATION_PASSED,
            WorkflowState.TEMPLATE_VALIDATING,
            WorkflowState.PRD_REVIEWING,
            roleSet(ActorRole.SYSTEM),
            guardList(),
            actionList(WorkflowActions.resetDraftFixAttempts())),

    REVIEW_REPORTED_DEFECTS(
            WorkflowCommandType.REVIEW_FOUND_DEFECTS,
            WorkflowState.PRD_REVIEWING,
            WorkflowState.PRD_REVISING,
            roleSet(ActorRole.SYSTEM),
            guardList(WorkflowGuards.autoRevisionRoundAvailable()),
            actionList(WorkflowActions.countAutoRevisionRound(), WorkflowActions.resetRevisionFixAttempts())),

    REVIEW_RAISED_USER_DECISION(
            WorkflowCommandType.REVIEW_RAISED_DECISION,
            WorkflowState.PRD_REVIEWING,
            WorkflowState.WAITING_USER_DECISION,
            roleSet(ActorRole.SYSTEM)),

    ACCEPTANCE_CONDITIONS_MET(
            WorkflowCommandType.REVIEW_ACCEPTED,
            WorkflowState.PRD_REVIEWING,
            WorkflowState.ACCEPTANCE_READY,
            roleSet(ActorRole.SYSTEM),
            guardList(WorkflowGuards.acceptanceReady()),
            actionList()),

    REVISION_SUBMITTED(
            WorkflowCommandType.SUBMIT_REVISION,
            WorkflowState.PRD_REVISING,
            WorkflowState.TEMPLATE_VALIDATING,
            roleSet(ActorRole.SYSTEM)),

    DECISION_MODIFY_BASELINE(
            WorkflowCommandType.DECIDE_MODIFY_BASELINE,
            WorkflowState.WAITING_USER_DECISION,
            WorkflowState.REQUIREMENT_CLARIFYING,
            roleSet(ActorRole.PRODUCT_DECISION_MAKER)),

    DECISION_ACCEPT_SUGGESTION(
            WorkflowCommandType.DECIDE_ACCEPT_SUGGESTION,
            WorkflowState.WAITING_USER_DECISION,
            WorkflowState.PRD_REVISING,
            roleSet(ActorRole.PRODUCT_DECISION_MAKER),
            guardList(),
            actionList(WorkflowActions.resetRevisionFixAttempts())),

    PRD_EXPORTED(
            WorkflowCommandType.EXPORT_PRD,
            WorkflowState.ACCEPTANCE_READY,
            WorkflowState.EXPORTED,
            roleSet(ActorRole.PRODUCT_DECISION_MAKER),
            guardList(),
            actionList(WorkflowActions.recordExport())),

    /** 不可恢复的技术失败：任意非终态都可进入 FAILED，但已经在 FAILED 的流程不再重复置失败。 */
    WORKFLOW_FAILED(
            WorkflowCommandType.FAIL_WORKFLOW,
            null,
            WorkflowState.FAILED,
            roleSet(ActorRole.SYSTEM),
            Set.of(WorkflowState.FAILED),
            guardList(),
            actionList(WorkflowActions.recordFailure())),

    FAILED_WORKFLOW_RETRIED(
            WorkflowCommandType.RETRY_FAILED_WORKFLOW,
            WorkflowState.FAILED,
            null,
            roleSet(ActorRole.SYSTEM, ActorRole.PROJECT_MEMBER),
            guardList(WorkflowGuards.retryable(), WorkflowGuards.automaticRetryAvailable()),
            actionList(WorkflowActions.clearFailure(), WorkflowActions.countAutomaticFailureRetry())),

    WORKFLOW_CANCELLED(
            WorkflowCommandType.CANCEL_WORKFLOW,
            null,
            WorkflowState.CANCELLED,
            roleSet(ActorRole.PROJECT_MEMBER, ActorRole.PRODUCT_DECISION_MAKER),
            guardList(WorkflowGuards.cancelReasonPresent()),
            actionList(WorkflowActions.recordCancel()));

    private final WorkflowCommandType commandType;
    private final WorkflowState from;
    private final WorkflowState to;
    private final Set<ActorRole> allowedRoles;
    private final Set<WorkflowState> excludedSources;
    private final List<TransitionGuard> guards;
    private final List<TransitionAction> actions;

    WorkflowTransition(WorkflowCommandType commandType, WorkflowState from, WorkflowState to, Set<ActorRole> allowedRoles) {
        this(commandType, from, to, allowedRoles, Set.of(), List.of(), List.of());
    }

    WorkflowTransition(
            WorkflowCommandType commandType,
            WorkflowState from,
            WorkflowState to,
            Set<ActorRole> allowedRoles,
            List<TransitionGuard> guards,
            List<TransitionAction> actions) {
        this(commandType, from, to, allowedRoles, Set.of(), guards, actions);
    }

    WorkflowTransition(
            WorkflowCommandType commandType,
            WorkflowState from,
            WorkflowState to,
            Set<ActorRole> allowedRoles,
            Set<WorkflowState> excludedSources,
            List<TransitionGuard> guards,
            List<TransitionAction> actions) {
        this.commandType = Objects.requireNonNull(commandType, "commandType");
        this.from = from;
        this.to = to;
        this.allowedRoles = Set.copyOf(allowedRoles);
        this.excludedSources = Set.copyOf(excludedSources);
        this.guards = List.copyOf(guards);
        this.actions = List.copyOf(actions);
    }

    /** 查找当前状态下可执行的迁移；终态没有迁移。 */
    public static Optional<WorkflowTransition> find(WorkflowCommandType commandType, WorkflowState currentState) {
        return Arrays.stream(values())
                .filter(transition -> transition.commandType == commandType)
                .filter(transition -> transition.acceptsSource(currentState))
                .findFirst();
    }

    public WorkflowCommandType commandType() {
        return commandType;
    }

    /** 来源状态；{@code null} 表示通配。 */
    public WorkflowState from() {
        return from;
    }

    /** 目标状态；{@code null} 表示由实例决定。 */
    public WorkflowState to() {
        return to;
    }

    public Set<ActorRole> allowedRoles() {
        return allowedRoles;
    }

    /** 通配来源时排除的状态。 */
    public Set<WorkflowState> excludedSources() {
        return excludedSources;
    }

    public List<TransitionGuard> guards() {
        return guards;
    }

    public List<TransitionAction> actions() {
        return actions;
    }

    public boolean isWildcardSource() {
        return from == null;
    }

    /** 该迁移是否接受指定状态作为来源。 */
    public boolean acceptsSource(WorkflowState currentState) {
        if (from != null) {
            return from == currentState;
        }
        return !currentState.isTerminal() && !excludedSources.contains(currentState);
    }

    /** 解析实际目标状态：失败重试回到失败来源状态。 */
    public WorkflowState resolveTarget(WorkflowInstance instance) {
        return to != null ? to : instance.failedFromState();
    }

    private static Set<ActorRole> roleSet(ActorRole... roles) {
        return Set.of(roles);
    }

    private static List<TransitionGuard> guardList(TransitionGuard... guards) {
        return List.of(guards);
    }

    private static List<TransitionAction> actionList(TransitionAction... actions) {
        return List.of(actions);
    }
}