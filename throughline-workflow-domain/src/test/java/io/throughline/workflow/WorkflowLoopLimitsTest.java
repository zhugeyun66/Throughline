package io.throughline.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class WorkflowLoopLimitsTest {

    @Test
    void autoRevisionStopsAtPolicyLimitAndEscalatesToUserDecision() {
        WorkflowDriver driver = WorkflowDriver.started().toReviewing();

        for (int round = 1; round <= 3; round++) {
            driver.send(WorkflowCommandType.REVIEW_FOUND_DEFECTS, ActorRole.SYSTEM);
            assertThat(driver.instance().autoRevisionRounds()).isEqualTo(round);
            driver.send(WorkflowCommandType.SUBMIT_REVISION, ActorRole.SYSTEM);
            driver.send(WorkflowCommandType.STRUCTURE_VALIDATION_PASSED, ActorRole.SYSTEM);
            assertThat(driver.state()).isEqualTo(WorkflowState.PRD_REVIEWING);
        }

        assertThatThrownBy(() -> driver.send(WorkflowCommandType.REVIEW_FOUND_DEFECTS, ActorRole.SYSTEM))
                .isInstanceOf(GuardViolationException.class)
                .satisfies(thrown -> assertThat(((GuardViolationException) thrown).code())
                        .isEqualTo("AUTO_REVISION_LIMIT_REACHED"));
        assertThat(driver.state()).isEqualTo(WorkflowState.PRD_REVIEWING);

        driver.send(WorkflowCommandType.REVIEW_RAISED_DECISION, ActorRole.SYSTEM);
        assertThat(driver.state()).isEqualTo(WorkflowState.WAITING_USER_DECISION);
    }

    @Test
    void confirmingNewBaselineResetsAutoRevisionRounds() {
        WorkflowDriver driver = WorkflowDriver.started().toReviewing();
        for (int round = 0; round < 3; round++) {
            driver.send(WorkflowCommandType.REVIEW_FOUND_DEFECTS, ActorRole.SYSTEM);
            driver.send(WorkflowCommandType.SUBMIT_REVISION, ActorRole.SYSTEM);
            driver.send(WorkflowCommandType.STRUCTURE_VALIDATION_PASSED, ActorRole.SYSTEM);
        }
        driver.send(WorkflowCommandType.REVIEW_RAISED_DECISION, ActorRole.SYSTEM);
        driver.send(WorkflowCommandType.DECIDE_MODIFY_BASELINE, ActorRole.PRODUCT_DECISION_MAKER);
        driver.send(WorkflowCommandType.PROPOSE_BASELINE, ActorRole.SYSTEM);
        driver.confirmBaseline(ActorRole.PRODUCT_DECISION_MAKER, FreezeReadiness.ready());
        driver.send(WorkflowCommandType.SUBMIT_PRD_DRAFT, ActorRole.SYSTEM);
        driver.send(WorkflowCommandType.STRUCTURE_VALIDATION_PASSED, ActorRole.SYSTEM);

        assertThat(driver.instance().autoRevisionRounds()).isZero();

        driver.send(WorkflowCommandType.REVIEW_FOUND_DEFECTS, ActorRole.SYSTEM);
        assertThat(driver.instance().autoRevisionRounds()).isEqualTo(1);
    }

    @Test
    void automaticConsultationIsLimited() {
        WorkflowDriver driver = WorkflowDriver.started().toDrafting();

        driver.consult(ActorRole.SYSTEM, ConsultationTrigger.PRE_DRAFT, "起草前会诊");
        driver.send(WorkflowCommandType.COMPLETE_EXPERT_CONSULTATION, ActorRole.SYSTEM);
        driver.consult(ActorRole.SYSTEM, ConsultationTrigger.PRE_SUBMIT, "提交前自检");
        driver.send(WorkflowCommandType.COMPLETE_EXPERT_CONSULTATION, ActorRole.SYSTEM);

        assertThat(driver.instance().autoConsultations()).isEqualTo(2);
        assertThatThrownBy(() -> driver.consult(ActorRole.SYSTEM, ConsultationTrigger.PRE_DRAFT, "第三次会诊"))
                .isInstanceOf(GuardViolationException.class)
                .satisfies(thrown -> assertThat(((GuardViolationException) thrown).code())
                        .isEqualTo("AUTO_CONSULTATION_LIMIT_REACHED"));
        assertThat(driver.state()).isEqualTo(WorkflowState.PRD_DRAFTING);
    }

    @Test
    void onDemandConsultationUsesProjectCap() {
        WorkflowPolicy policy = new WorkflowPolicy(3, 2, 1, 3, 3, 3);
        WorkflowDriver driver = WorkflowDriver.started(policy).toDrafting();

        driver.consult(ActorRole.PROJECT_MEMBER, ConsultationTrigger.ON_DEMAND, "复杂规则咨询");
        driver.send(WorkflowCommandType.COMPLETE_EXPERT_CONSULTATION, ActorRole.SYSTEM);

        assertThat(driver.instance().onDemandConsultations()).isEqualTo(1);
        assertThatThrownBy(() -> driver.consult(ActorRole.PROJECT_MEMBER, ConsultationTrigger.ON_DEMAND, "第二次咨询"))
                .isInstanceOf(GuardViolationException.class)
                .satisfies(thrown -> assertThat(((GuardViolationException) thrown).code())
                        .isEqualTo("ON_DEMAND_CONSULTATION_LIMIT_REACHED"));
    }

    @Test
    void consultationTriggerMustMatchActor() {
        WorkflowDriver driver = WorkflowDriver.started().toDrafting();

        assertThatThrownBy(() -> driver.consult(ActorRole.PROJECT_MEMBER, ConsultationTrigger.PRE_DRAFT, "自动会诊由人工发起"))
                .isInstanceOf(GuardViolationException.class)
                .satisfies(thrown -> assertThat(((GuardViolationException) thrown).code())
                        .isEqualTo("CONSULTATION_ACTOR_MISMATCH"));

        assertThatThrownBy(() -> driver.consult(ActorRole.SYSTEM, ConsultationTrigger.ON_DEMAND, "按需咨询由系统发起"))
                .isInstanceOf(GuardViolationException.class)
                .satisfies(thrown -> assertThat(((GuardViolationException) thrown).code())
                        .isEqualTo("CONSULTATION_ACTOR_MISMATCH"));

        assertThat(driver.state()).isEqualTo(WorkflowState.PRD_DRAFTING);
    }

    @Test
    void draftStructureFixLoopIsBoundedForSystemButOverridableByHuman() {
        WorkflowDriver driver = WorkflowDriver.started().toTemplateValidating();

        for (int attempt = 1; attempt <= 3; attempt++) {
            driver.send(WorkflowCommandType.RETURN_DRAFT_FOR_STRUCTURE_FIX, ActorRole.SYSTEM);
            assertThat(driver.instance().draftFixAttempts()).isEqualTo(attempt);
            driver.send(WorkflowCommandType.SUBMIT_PRD_DRAFT, ActorRole.SYSTEM);
        }

        assertThatThrownBy(() -> driver.send(WorkflowCommandType.RETURN_DRAFT_FOR_STRUCTURE_FIX, ActorRole.SYSTEM))
                .isInstanceOf(GuardViolationException.class)
                .satisfies(thrown -> assertThat(((GuardViolationException) thrown).code())
                        .isEqualTo("DRAFT_FIX_LIMIT_REACHED"));
        assertThat(driver.state()).isEqualTo(WorkflowState.TEMPLATE_VALIDATING);

        driver.instance().drainEvents();
        driver.send(WorkflowCommandType.RETURN_DRAFT_FOR_STRUCTURE_FIX, ActorRole.PROJECT_MEMBER, "人工确认继续返工");

        assertThat(driver.state()).isEqualTo(WorkflowState.PRD_DRAFTING);
        assertThat(driver.instance().drainEvents()).singleElement()
                .satisfies(event -> {
                    assertThat(event.manualOverrideCode()).isEqualTo("DRAFT_FIX_LIMIT_REACHED");
                    assertThat(event.actor()).isEqualTo(ActorRole.PROJECT_MEMBER);
                    assertThat(event.reason()).isEqualTo("人工确认继续返工");
                });
    }

    @Test
    void revisionStructureFixLoopIsBoundedAndResetOnNewRound() {
        WorkflowDriver driver = WorkflowDriver.started().toReviewing();
        driver.send(WorkflowCommandType.REVIEW_FOUND_DEFECTS, ActorRole.SYSTEM);
        driver.send(WorkflowCommandType.SUBMIT_REVISION, ActorRole.SYSTEM);

        for (int attempt = 1; attempt <= 3; attempt++) {
            driver.send(WorkflowCommandType.RETURN_REVISION_FOR_STRUCTURE_FIX, ActorRole.SYSTEM);
            assertThat(driver.instance().revisionFixAttempts()).isEqualTo(attempt);
            driver.send(WorkflowCommandType.SUBMIT_REVISION, ActorRole.SYSTEM);
        }

        assertThatThrownBy(() -> driver.send(WorkflowCommandType.RETURN_REVISION_FOR_STRUCTURE_FIX, ActorRole.SYSTEM))
                .isInstanceOf(GuardViolationException.class)
                .satisfies(thrown -> assertThat(((GuardViolationException) thrown).code())
                        .isEqualTo("REVISION_FIX_LIMIT_REACHED"));

        driver.send(WorkflowCommandType.RETURN_REVISION_FOR_STRUCTURE_FIX, ActorRole.PRODUCT_DECISION_MAKER, "人工确认继续返工");
        driver.send(WorkflowCommandType.SUBMIT_REVISION, ActorRole.SYSTEM);
        driver.send(WorkflowCommandType.STRUCTURE_VALIDATION_PASSED, ActorRole.SYSTEM);
        driver.send(WorkflowCommandType.REVIEW_FOUND_DEFECTS, ActorRole.SYSTEM);

        assertThat(driver.instance().revisionFixAttempts()).isZero();
    }

    @Test
    void passingStructureValidationResetsDraftFixAttempts() {
        WorkflowDriver driver = WorkflowDriver.started().toTemplateValidating();
        driver.send(WorkflowCommandType.RETURN_DRAFT_FOR_STRUCTURE_FIX, ActorRole.SYSTEM);
        driver.send(WorkflowCommandType.SUBMIT_PRD_DRAFT, ActorRole.SYSTEM);
        assertThat(driver.instance().draftFixAttempts()).isEqualTo(1);

        driver.send(WorkflowCommandType.STRUCTURE_VALIDATION_PASSED, ActorRole.SYSTEM);

        assertThat(driver.instance().draftFixAttempts()).isZero();
    }

    @Test
    void userDecidedRevisionDoesNotConsumeAutoRounds() {
        WorkflowDriver driver = WorkflowDriver.started().toDrafting();
        driver.consult(ActorRole.SYSTEM, ConsultationTrigger.PRE_DRAFT, "起草前会诊");
        driver.send(WorkflowCommandType.RAISE_USER_DECISION, ActorRole.SYSTEM);
        driver.send(WorkflowCommandType.DECIDE_ACCEPT_SUGGESTION, ActorRole.PRODUCT_DECISION_MAKER);

        assertThat(driver.state()).isEqualTo(WorkflowState.PRD_REVISING);
        assertThat(driver.instance().autoRevisionRounds()).isZero();
    }

    @Test
    void expertConsultationCanRaiseUserDecision() {
        WorkflowDriver driver = WorkflowDriver.started().toDrafting();
        driver.consult(ActorRole.SYSTEM, ConsultationTrigger.PRE_DRAFT, "起草前会诊");

        driver.send(WorkflowCommandType.RAISE_USER_DECISION, ActorRole.SYSTEM);

        assertThat(driver.state()).isEqualTo(WorkflowState.WAITING_USER_DECISION);
    }

    @Test
    void automaticRetryIsLimitedAndHumanCanOverride() {
        WorkflowDriver driver = WorkflowDriver.started();

        for (int attempt = 1; attempt <= 3; attempt++) {
            driver.fail(ActorRole.SYSTEM, "CODEX_UNAVAILABLE", "Codex 连接器不可用");
            assertThat(driver.state()).isEqualTo(WorkflowState.FAILED);
            driver.send(WorkflowCommandType.RETRY_FAILED_WORKFLOW, ActorRole.SYSTEM);
            assertThat(driver.instance().automaticFailureRetries()).isEqualTo(attempt);
            assertThat(driver.state()).isEqualTo(WorkflowState.REQUIREMENT_CLARIFYING);
        }

        driver.fail(ActorRole.SYSTEM, "CODEX_UNAVAILABLE", "Codex 连接器不可用");
        assertThatThrownBy(() -> driver.send(WorkflowCommandType.RETRY_FAILED_WORKFLOW, ActorRole.SYSTEM))
                .isInstanceOf(GuardViolationException.class)
                .satisfies(thrown -> assertThat(((GuardViolationException) thrown).code())
                        .isEqualTo("AUTO_RETRY_LIMIT_REACHED"));
        assertThat(driver.state()).isEqualTo(WorkflowState.FAILED);

        driver.instance().drainEvents();
        driver.send(WorkflowCommandType.RETRY_FAILED_WORKFLOW, ActorRole.PROJECT_MEMBER, "人工恢复");

        assertThat(driver.state()).isEqualTo(WorkflowState.REQUIREMENT_CLARIFYING);
        assertThat(driver.instance().automaticFailureRetries()).isEqualTo(3);
        assertThat(driver.instance().drainEvents()).singleElement()
                .satisfies(event -> {
                    assertThat(event.manualOverrideCode()).isEqualTo("AUTO_RETRY_LIMIT_REACHED");
                    assertThat(event.actor()).isEqualTo(ActorRole.PROJECT_MEMBER);
                });
    }

    @Test
    void humanRetryDoesNotConsumeAutomaticBudget() {
        WorkflowDriver driver = WorkflowDriver.started();

        driver.fail(ActorRole.SYSTEM, "CODEX_UNAVAILABLE", "Codex 连接器不可用");
        driver.send(WorkflowCommandType.RETRY_FAILED_WORKFLOW, ActorRole.PROJECT_MEMBER, "人工恢复");
        driver.fail(ActorRole.SYSTEM, "CODEX_UNAVAILABLE", "Codex 连接器不可用");
        driver.send(WorkflowCommandType.RETRY_FAILED_WORKFLOW, ActorRole.PROJECT_MEMBER, "人工恢复");

        assertThat(driver.instance().automaticFailureRetries()).isZero();

        driver.fail(ActorRole.SYSTEM, "CODEX_UNAVAILABLE", "Codex 连接器不可用");
        driver.send(WorkflowCommandType.RETRY_FAILED_WORKFLOW, ActorRole.SYSTEM);

        assertThat(driver.instance().automaticFailureRetries()).isEqualTo(1);
    }

    @Test
    void automaticRetryCanBeDisabledByPolicy() {
        WorkflowDriver driver = WorkflowDriver.started(new WorkflowPolicy(3, 2, 5, 3, 3, 0));
        driver.fail(ActorRole.SYSTEM, "CODEX_UNAVAILABLE", "Codex 连接器不可用");

        assertThatThrownBy(() -> driver.send(WorkflowCommandType.RETRY_FAILED_WORKFLOW, ActorRole.SYSTEM))
                .isInstanceOf(GuardViolationException.class)
                .satisfies(thrown -> assertThat(((GuardViolationException) thrown).code())
                        .isEqualTo("AUTO_RETRY_LIMIT_REACHED"));

        driver.send(WorkflowCommandType.RETRY_FAILED_WORKFLOW, ActorRole.PROJECT_MEMBER, "人工恢复");
        assertThat(driver.state()).isEqualTo(WorkflowState.REQUIREMENT_CLARIFYING);
    }

    @Test
    void confirmingNewBaselineResetsAutomaticRetryBudget() {
        WorkflowDriver driver = WorkflowDriver.started();
        for (int attempt = 0; attempt < 3; attempt++) {
            driver.fail(ActorRole.SYSTEM, "CODEX_UNAVAILABLE", "Codex 连接器不可用");
            driver.send(WorkflowCommandType.RETRY_FAILED_WORKFLOW, ActorRole.SYSTEM);
        }
        assertThat(driver.instance().automaticFailureRetries()).isEqualTo(3);

        driver.toWaitingBaselineConfirm();
        driver.confirmBaseline(ActorRole.PRODUCT_DECISION_MAKER, FreezeReadiness.ready());

        assertThat(driver.instance().automaticFailureRetries()).isZero();
    }

    @Test
    void failureAndRetryDoNotConsumeLoopCounters() {
        WorkflowDriver driver = WorkflowDriver.started().toDrafting();
        driver.consult(ActorRole.SYSTEM, ConsultationTrigger.PRE_DRAFT, "起草前会诊");
        driver.send(WorkflowCommandType.COMPLETE_EXPERT_CONSULTATION, ActorRole.SYSTEM);

        driver.fail(ActorRole.SYSTEM, "AGENT_TIMEOUT", "超时");
        driver.send(WorkflowCommandType.RETRY_FAILED_WORKFLOW, ActorRole.SYSTEM);

        assertThat(driver.instance().autoConsultations()).isEqualTo(1);
        assertThat(driver.instance().autoRevisionRounds()).isZero();
        assertThat(driver.instance().draftFixAttempts()).isZero();
        assertThat(driver.instance().revisionFixAttempts()).isZero();
    }
}