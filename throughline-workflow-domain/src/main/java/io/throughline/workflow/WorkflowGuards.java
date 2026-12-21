package io.throughline.workflow;

/**
 * 迁移守卫集合。守卫是确定性规则，不调用任何模型。
 */
public final class WorkflowGuards {

    private WorkflowGuards() {
    }

    /** 冻结前置条件（技术方案 §7.2）。 */
    public static TransitionGuard freezeReady() {
        return context -> {
            if (!(context.command() instanceof WorkflowCommand.ConfirmBaseline command)) {
                return GuardDecision.deny("MISSING_FREEZE_PAYLOAD", "确认需求基线必须携带基线版本与冻结就绪检查结果");
            }
            if (!command.readiness().isReady()) {
                return GuardDecision.deny("BASELINE_NOT_FREEZABLE", String.join("；", command.readiness().blockingReasons()));
            }
            return GuardDecision.allow();
        };
    }

    /** 验收条件（技术方案 §7.8）。 */
    public static TransitionGuard acceptanceReady() {
        return context -> {
            if (!(context.command() instanceof WorkflowCommand.ReviewAccepted command)) {
                return GuardDecision.deny("MISSING_ACCEPTANCE_PAYLOAD", "进入验收就绪必须携带验收条件检查结果");
            }
            if (!command.readiness().isReady()) {
                return GuardDecision.deny("ACCEPTANCE_CONDITIONS_NOT_MET", String.join("；", command.readiness().blockingReasons()));
            }
            return GuardDecision.allow();
        };
    }

    /** 自动修订轮次上限（技术方案 §7.7）：达到上限后必须进入人工决策，不允许静默通过。 */
    public static TransitionGuard autoRevisionRoundAvailable() {
        return context -> {
            int used = context.instance().autoRevisionRounds();
            int max = context.policy().maxAutoRevisionRounds();
            if (used >= max) {
                return GuardDecision.deny(
                        "AUTO_REVISION_LIMIT_REACHED",
                        "同一需求基线下自动修订已达上限 " + max + " 轮，需要人工决策");
            }
            return GuardDecision.allow();
        };
    }

    /** 自动咨询只能由工作流服务发起，按需咨询只能由人工发起。 */
    public static TransitionGuard consultationTriggerMatchesActor() {
        return context -> {
            if (!(context.command() instanceof WorkflowCommand.RequestExpertConsultation command)) {
                return GuardDecision.deny("MISSING_CONSULTATION_PAYLOAD", "发起专家咨询必须携带咨询触发类型与主题");
            }
            boolean automatic = command.trigger().isAutomatic();
            boolean system = context.command().actor() == ActorRole.SYSTEM;
            if (automatic != system) {
                return GuardDecision.deny(
                        "CONSULTATION_ACTOR_MISMATCH",
                        automatic ? "自动咨询只能由工作流服务发起" : "按需咨询只能由人工发起");
            }
            return GuardDecision.allow();
        };
    }

    /** 咨询次数上限（技术方案 §7.4）。 */
    public static TransitionGuard consultationBudgetAvailable() {
        return context -> {
            if (!(context.command() instanceof WorkflowCommand.RequestExpertConsultation command)) {
                return GuardDecision.deny("MISSING_CONSULTATION_PAYLOAD", "发起专家咨询必须携带咨询触发类型与主题");
            }
            if (command.trigger().isAutomatic()) {
                int max = context.policy().maxAutoConsultations();
                if (context.instance().autoConsultations() >= max) {
                    return GuardDecision.deny("AUTO_CONSULTATION_LIMIT_REACHED", "自动咨询已达上限 " + max + " 次");
                }
            } else {
                int max = context.policy().maxOnDemandConsultations();
                if (context.instance().onDemandConsultations() >= max) {
                    return GuardDecision.deny("ON_DEMAND_CONSULTATION_LIMIT_REACHED", "按需咨询已达项目上限 " + max + " 次");
                }
            }
            return GuardDecision.allow();
        };
    }

    /** 初稿结构返工次数上限；超限后只有人工可以继续，并写入事件留痕。 */
    public static TransitionGuard draftFixAttemptsAvailable() {
        return context -> loopLimit(
                context.instance().draftFixAttempts(),
                context.policy().maxDraftFixAttempts(),
                "DRAFT_FIX_LIMIT_REACHED",
                "初稿结构返工已达上限 ");
    }

    /** 修订稿结构返工次数上限；超限后只有人工可以继续，并写入事件留痕。 */
    public static TransitionGuard revisionFixAttemptsAvailable() {
        return context -> loopLimit(
                context.instance().revisionFixAttempts(),
                context.policy().maxRevisionFixAttempts(),
                "REVISION_FIX_LIMIT_REACHED",
                "修订稿结构返工已达上限 ");
    }

    /**
     * 系统自动失败重试次数上限；超限后只有人工可以恢复，并写入事件留痕。
     *
     * <p>人工重试不消耗自动预算，但超限时属于“人工越过”，会写入事件留痕。
     * 失败 → 重试本身也是自动循环，§2.2 要求有最大轮次。
     */
    public static TransitionGuard automaticRetryAvailable() {
        return context -> loopLimit(
                context.instance().automaticFailureRetries(),
                context.policy().maxFailureRetries(),
                "AUTO_RETRY_LIMIT_REACHED",
                "自动失败重试已达上限 ");
    }

    /** 只有记录了失败来源状态的工作流才能重试。 */
    public static TransitionGuard retryable() {
        return context -> context.instance().failedFromState() == null
                ? GuardDecision.deny("NOT_RETRYABLE", "没有可恢复的失败来源状态")
                : GuardDecision.allow();
    }

    /** 取消必须给出原因，便于审计。 */
    public static TransitionGuard cancelReasonPresent() {
        return context -> {
            String reason = context.command().reason();
            return reason == null || reason.isBlank()
                    ? GuardDecision.deny("CANCEL_REASON_REQUIRED", "取消工作流必须提供原因")
                    : GuardDecision.allow();
        };
    }

    private static GuardDecision loopLimit(int used, int max, String code, String prefix) {
        if (used >= max) {
            return GuardDecision.denyLoopLimit(code, prefix + max + " 次");
        }
        return GuardDecision.allow();
    }
}