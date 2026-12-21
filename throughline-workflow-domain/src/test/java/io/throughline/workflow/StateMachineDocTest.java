package io.throughline.workflow;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * 保证状态迁移表文档与代码一致：每个状态和每条迁移都必须在文档中出现。
 */
class StateMachineDocTest {

    @Test
    void everyStateIsDocumented() throws IOException {
        String doc = readDoc();

        assertThat(Arrays.stream(WorkflowState.values()))
                .allSatisfy(state -> assertThat(doc).as(state.name()).contains("`" + state.name() + "`"));
    }

    @Test
    void everyTransitionIsDocumented() throws IOException {
        String doc = readDoc();

        assertThat(Arrays.stream(WorkflowTransition.values()))
                .allSatisfy(transition -> assertThat(doc).as(transition.name()).contains("`" + transition.name() + "`"));
    }

    private String readDoc() throws IOException {
        return Files.readString(Path.of(System.getProperty("throughline.docs.dir"), "state-machine.md"));
    }
}