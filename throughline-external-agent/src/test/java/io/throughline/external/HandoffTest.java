package io.throughline.external;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.application.security.Actor;
import io.throughline.application.security.AuditEntry;
import io.throughline.artifact.AgentRun;
import io.throughline.artifact.ContentHash;
import io.throughline.workflow.ActorRole;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 半自动交接包：导出幂等、导入保留输入摘要与人工操作审计（技术方案 §11.3）。
 */
class HandoffTest {

    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");

    private static ExternalAgentRequest request() {
        return new ExternalAgentRequest(
                "workbuddy", "project-1", UUID.randomUUID(), AgentRun.Role.PRD_AUTHOR, "task-1", "key-1",
                java.time.Duration.ofMinutes(1), "{\"baseline\":\"REQ-v1.0\"}", Map.of("profile", "prd-author"));
    }

    @Test
    void exportIsIdempotentAndCarriesInputDigest(@TempDir Path root) {
        FileHandoffStore store = new FileHandoffStore(root);

        HandoffPackage first = store.export(request(), "说明", NOW);
        HandoffPackage second = store.export(request(), "说明", NOW.plusSeconds(60));

        assertThat(second.packageId()).isEqualTo(first.packageId());
        assertThat(second.exportedAt()).isEqualTo(NOW);
        assertThat(first.inputDigest()).isEqualTo(ContentHash.of("{\"baseline\":\"REQ-v1.0\"}").hex());
        assertThat(store.findPackage(first.packageId())).isPresent();
        assertThat(store.findPackage("handoff-unknown")).isEmpty();
    }

    @Test
    void importKeepsDigestOperatorAndTime(@TempDir Path root) {
        FileHandoffStore store = new FileHandoffStore(root);
        HandoffPackage handoff = store.export(request(), "说明", NOW);

        ImportedHandoff imported = store.importResult(handoff.packageId(), "{\"sections\":{}}", "operator-1", NOW);

        assertThat(imported.inputDigest()).isEqualTo(handoff.inputDigest());
        assertThat(imported.operator()).isEqualTo("operator-1");
        assertThat(imported.importedAt()).isEqualTo(NOW);
        assertThat(store.findImported("key-1")).contains(imported);
        assertThat(store.findImported("key-unknown")).isEmpty();
    }

    @Test
    void importingUnknownPackageIsRejected(@TempDir Path root) {
        FileHandoffStore store = new FileHandoffStore(root);

        assertThatThrownBy(() -> store.importResult("handoff-missing", "{}", "operator-1", NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void importWritesAuditEntry(@TempDir Path root) {
        List<AuditEntry> entries = new ArrayList<>();
        HandoffService service = new HandoffService(new FileHandoffStore(root), entries::add);
        HandoffPackage handoff = service.export(request(), "说明", NOW);

        service.importResult(handoff.packageId(), "{\"sections\":{}}", new Actor("operator-1", ActorRole.PROJECT_MEMBER), NOW);

        assertThat(entries).singleElement().satisfies(entry -> {
            assertThat(entry.action()).isEqualTo("HANDOFF_IMPORT");
            assertThat(entry.actorId()).isEqualTo("operator-1");
            assertThat(entry.projectId()).isEqualTo("project-1");
            assertThat(entry.resourceVersion()).isEqualTo(handoff.inputDigest());
        });
    }

    @Test
    void reviewIsolationGuardRejectsForbiddenFields() {
        ReviewIsolationGuard.verify("{\"round\":1,\"previousFindings\":[]}");

        assertThatThrownBy(() -> ReviewIsolationGuard.verify("{\"round\":1,\"authorPrivateNotes\":[\"x\"]}"))
                .isInstanceOf(io.throughline.application.agent.AgentInvocationException.class);
        assertThatThrownBy(() -> ReviewIsolationGuard.verify("{\"expertAdvice\":[]}"))
                .isInstanceOf(io.throughline.application.agent.AgentInvocationException.class);
    }
}
