package io.throughline.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class WorkflowTransitionTableTest {

    /** 技术方案 §6 状态图中的全部迁移（失败边在实现中放宽为通配，见 state-machine.md）。 */
    static Stream<Arguments> designTransitions() {
        return Stream.of(
                arguments(WorkflowCommandType.REQUEST_CLARIFICATION,
                        WorkflowState.REQUIREMENT_CLARIFYING, WorkflowState.WAITING_USER_CLARIFICATION),
                arguments(WorkflowCommandType.SUBMIT_CLARIFICATION_ANSWERS,
                        WorkflowState.WAITING_USER_CLARIFICATION, WorkflowState.REQUIREMENT_CLARIFYING),
                arguments(WorkflowCommandType.PROPOSE_BASELINE,
                        WorkflowState.REQUIREMENT_CLARIFYING, WorkflowState.WAITING_BASELINE_CONFIRM),
                arguments(WorkflowCommandType.REQUEST_BASELINE_REVISION,
                        WorkflowState.WAITING_BASELINE_CONFIRM, WorkflowState.REQUIREMENT_CLARIFYING),
                arguments(WorkflowCommandType.CONFIRM_BASELINE,
                        WorkflowState.WAITING_BASELINE_CONFIRM, WorkflowState.PRD_DRAFTING),
                arguments(WorkflowCommandType.REQUEST_EXPERT_CONSULTATION,
                        WorkflowState.PRD_DRAFTING, WorkflowState.EXPERT_CONSULTING),
                arguments(WorkflowCommandType.COMPLETE_EXPERT_CONSULTATION,
                        WorkflowState.EXPERT_CONSULTING, WorkflowState.PRD_DRAFTING),
                arguments(WorkflowCommandType.RAISE_USER_DECISION,
                        WorkflowState.EXPERT_CONSULTING, WorkflowState.WAITING_USER_DECISION),
                arguments(WorkflowCommandType.SUBMIT_PRD_DRAFT,
                        WorkflowState.PRD_DRAFTING, WorkflowState.TEMPLATE_VALIDATING),
                arguments(WorkflowCommandType.RETURN_DRAFT_FOR_STRUCTURE_FIX,
                        WorkflowState.TEMPLATE_VALIDATING, WorkflowState.PRD_DRAFTING),
                arguments(WorkflowCommandType.RETURN_REVISION_FOR_STRUCTURE_FIX,
                        WorkflowState.TEMPLATE_VALIDATING, WorkflowState.PRD_REVISING),
                arguments(WorkflowCommandType.STRUCTURE_VALIDATION_PASSED,
                        WorkflowState.TEMPLATE_VALIDATING, WorkflowState.PRD_REVIEWING),
                arguments(WorkflowCommandType.REVIEW_FOUND_DEFECTS,
                        WorkflowState.PRD_REVIEWING, WorkflowState.PRD_REVISING),
                arguments(WorkflowCommandType.SUBMIT_REVISION,
                        WorkflowState.PRD_REVISING, WorkflowState.TEMPLATE_VALIDATING),
                arguments(WorkflowCommandType.REVIEW_RAISED_DECISION,
                        WorkflowState.PRD_REVIEWING, WorkflowState.WAITING_USER_DECISION),
                arguments(WorkflowCommandType.DECIDE_MODIFY_BASELINE,
                        WorkflowState.WAITING_USER_DECISION, WorkflowState.REQUIREMENT_CLARIFYING),
                arguments(WorkflowCommandType.DECIDE_ACCEPT_SUGGESTION,
                        WorkflowState.WAITING_USER_DECISION, WorkflowState.PRD_REVISING),
                arguments(WorkflowCommandType.REVIEW_ACCEPTED,
                        WorkflowState.PRD_REVIEWING, WorkflowState.ACCEPTANCE_READY),
                arguments(WorkflowCommandType.EXPORT_PRD,
                        WorkflowState.ACCEPTANCE_READY, WorkflowState.EXPORTED),
                arguments(WorkflowCommandType.FAIL_WORKFLOW,
                        WorkflowState.PRD_DRAFTING, WorkflowState.FAILED),
                arguments(WorkflowCommandType.FAIL_WORKFLOW,
                        WorkflowState.PRD_REVIEWING, WorkflowState.FAILED));
    }

    @ParameterizedTest
    @MethodSource("designTransitions")
    void designTransitionExists(WorkflowCommandType command, WorkflowState from, WorkflowState to) {
        WorkflowTransition transition = WorkflowTransition.find(command, from).orElseThrow();

        assertThat(transition.commandType()).isEqualTo(command);
        assertThat(transition.to()).isEqualTo(to);
        assertThat(transition.acceptsSource(from)).isTrue();
    }

    @Test
    void failIsAllowedFromEveryNonTerminalStateExceptFailed() {
        for (WorkflowState state : WorkflowState.values()) {
            if (state.isTerminal() || state == WorkflowState.FAILED) {
                assertThat(WorkflowTransition.find(WorkflowCommandType.FAIL_WORKFLOW, state))
                        .as(state.name())
                        .isEmpty();
                continue;
            }
            WorkflowTransition transition =
                    WorkflowTransition.find(WorkflowCommandType.FAIL_WORKFLOW, state).orElseThrow();
            assertThat(transition.to()).isEqualTo(WorkflowState.FAILED);
            assertThat(transition.allowedRoles()).containsExactly(ActorRole.SYSTEM);
            assertThat(transition.excludedSources()).containsExactly(WorkflowState.FAILED);
        }
    }

    @Test
    void terminalStatesHaveNoOutgoingTransitions() {
        for (WorkflowState state : WorkflowState.values()) {
            if (!state.isTerminal()) {
                continue;
            }
            for (WorkflowCommandType command : WorkflowCommandType.values()) {
                assertThat(WorkflowTransition.find(command, state))
                        .as("%s + %s", state, command)
                        .isEmpty();
            }
        }
    }

    @Test
    void everyCommandTypeIsUsedByAtLeastOneTransition() {
        Set<WorkflowCommandType> used = Arrays.stream(WorkflowTransition.values())
                .map(WorkflowTransition::commandType)
                .collect(Collectors.toSet());

        assertThat(used).containsExactlyInAnyOrder(WorkflowCommandType.values());
    }

    @Test
    void commandAndSourcePairsAreUnique() {
        List<String> keys = Arrays.stream(WorkflowTransition.values())
                .map(transition -> transition.commandType() + "@" + transition.from())
                .toList();

        assertThat(keys).doesNotHaveDuplicates();
    }

    @Test
    void everyTransitionDeclaresAllowedRoles() {
        assertThat(Arrays.stream(WorkflowTransition.values()))
                .allSatisfy(transition -> assertThat(transition.allowedRoles()).isNotEmpty());
    }

    @Test
    void wildcardSourceTransitionsAreCancelAndFail() {
        assertThat(Arrays.stream(WorkflowTransition.values()).filter(WorkflowTransition::isWildcardSource))
                .extracting(WorkflowTransition::commandType)
                .containsExactlyInAnyOrder(WorkflowCommandType.CANCEL_WORKFLOW, WorkflowCommandType.FAIL_WORKFLOW);
    }

    @Test
    void cancelAcceptsEveryNonTerminalStateIncludingFailed() {
        for (WorkflowState state : WorkflowState.values()) {
            if (state.isTerminal()) {
                continue;
            }
            assertThat(WorkflowTransition.find(WorkflowCommandType.CANCEL_WORKFLOW, state))
                    .as(state.name())
                    .isPresent();
        }
    }

    @Test
    void onlyRetryHasDynamicTarget() {
        assertThat(Arrays.stream(WorkflowTransition.values()).filter(transition -> transition.to() == null))
                .extracting(WorkflowTransition::commandType)
                .containsExactly(WorkflowCommandType.RETRY_FAILED_WORKFLOW);
    }

    @Test
    void payloadCommandsCannotBePlain() {
        for (WorkflowCommandType type : WorkflowCommandType.values()) {
            if (!type.requiresPayload()) {
                continue;
            }
            assertThatThrownBy(() -> WorkflowCommand.plain(type, ActorRole.SYSTEM, 0, "cmd", WorkflowDriver.NOW, null))
                    .as(type.name())
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}