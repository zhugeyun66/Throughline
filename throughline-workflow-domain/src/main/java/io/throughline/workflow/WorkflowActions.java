package io.throughline.workflow;

/**
 * 迁移后置动作集合。动作只更新聚合内部状态，不改变工作流状态。
 */
public final class WorkflowActions {

    private WorkflowActions() {
    }

    /** 绑定需求基线版本并重置循环计数（新的基线意味着新的自动循环预算）。 */
    public static TransitionAction bindBaseline() {
        return context -> {
            WorkflowCommand.ConfirmBaseline command = (WorkflowCommand.ConfirmBaseline) context.command();
            context.instance().bindBaseline(command.baselineVersion());
        };
    }

    public static TransitionAction countConsultation() {
        return context -> {
            WorkflowCommand.RequestExpertConsultation command = (WorkflowCommand.RequestExpertConsultation) context.command();
            if (command.trigger().isAutomatic()) {
                context.instance().incrementAutoConsultations();
            } else {
                context.instance().incrementOnDemandConsultations();
            }
        };
    }

    public static TransitionAction countAutoRevisionRound() {
        return context -> context.instance().incrementAutoRevisionRounds();
    }

    public static TransitionAction countDraftFixAttempt() {
        return context -> context.instance().incrementDraftFixAttempts();
    }

    public static TransitionAction countRevisionFixAttempt() {
        return context -> context.instance().incrementRevisionFixAttempts();
    }

    /** 只统计系统自动发起的失败重试；人工重试不消耗自动预算。 */
    public static TransitionAction countAutomaticFailureRetry() {
        return context -> {
            if (context.command().actor() == ActorRole.SYSTEM) {
                context.instance().incrementAutomaticFailureRetries();
            }
        };
    }

    public static TransitionAction resetDraftFixAttempts() {
        return context -> context.instance().resetDraftFixAttempts();
    }

    public static TransitionAction resetRevisionFixAttempts() {
        return context -> context.instance().resetRevisionFixAttempts();
    }

    public static TransitionAction recordFailure() {
        return context -> {
            WorkflowCommand.FailWorkflow command = (WorkflowCommand.FailWorkflow) context.command();
            context.instance().recordFailure(command.errorCode(), command.message());
        };
    }

    public static TransitionAction clearFailure() {
        return context -> context.instance().clearFailure();
    }

    public static TransitionAction recordExport() {
        return context -> {
            WorkflowCommand.ExportPrd command = (WorkflowCommand.ExportPrd) context.command();
            context.instance().recordExport(command.prdVersion());
        };
    }

    public static TransitionAction recordCancel() {
        return context -> context.instance().recordCancel(context.command().reason());
    }
}