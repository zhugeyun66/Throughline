package io.throughline.application.export;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.artifact.ArtifactAuthor;
import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.template.export.ExportMetadata;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.WorkflowInstance;
import io.throughline.workflow.WorkflowSnapshot;
import io.throughline.workflow.WorkflowState;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * 导出文档装配：版本信息优先取工作流快照，缺失时回退到修订输入版本引用。
 */
class ExportDocumentsTest {

    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");

    @Test
    void metadataPrefersWorkflowSnapshotAndRendersCleanPrd() {
        WorkflowInstance instance = instance("REQ-v1.1");
        ArtifactRevision revision = revision(Map.of("requirementBaseline", "REQ-v0.9", "template", "TPL-v0.1"));

        ExportMetadata metadata = ExportDocuments.metadata(instance, revision, NOW);

        assertThat(metadata.prdVersion()).isEqualTo(ArtifactVersion.parse("PRD-v1.1"));
        assertThat(metadata.requirementBaselineVersion()).isEqualTo("REQ-v1.1");
        assertThat(metadata.templateVersion()).isEqualTo("TPL-v1.0");
        assertThat(metadata.exportedAt()).isEqualTo(NOW);
        assertThat(metadata.contentSha256()).isEqualTo(revision.sha256().hex());

        String rendered = ExportDocuments.renderPrd(instance, revision, NOW);
        assertThat(rendered)
                .contains("# 示例 PRD", "> - PRD 版本：PRD-v1.1", "> - 需求基线版本：REQ-v1.1",
                        "> - 模板版本：TPL-v1.0", "> - 内容 SHA-256：" + revision.sha256().hex())
                .doesNotContain("<script>", "javascript:");
    }

    @Test
    void metadataFallsBackToRevisionInputVersionsThenUnknown() {
        ArtifactRevision revision = revision(Map.of("requirementBaseline", "REQ-v1.0"));
        ExportMetadata fromInputs = ExportDocuments.metadata(instance(null), revision, NOW);
        assertThat(fromInputs.requirementBaselineVersion()).isEqualTo("REQ-v1.0");
        assertThat(fromInputs.templateVersion()).isEqualTo("TPL-v1.0");

        ExportMetadata unknown = ExportDocuments.metadata(instance("  "), revision(Map.of()), NOW);
        assertThat(unknown.requirementBaselineVersion()).isEqualTo("未记录");
        assertThat(unknown.templateVersion()).isEqualTo("TPL-v1.0");
    }

    @Test
    void rejectsNullArguments() {
        ArtifactRevision revision = revision(Map.of());
        assertThatThrownBy(() -> ExportDocuments.metadata(null, revision, NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> ExportDocuments.metadata(instance(null), null, NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> ExportDocuments.metadata(instance(null), revision, null))
                .isInstanceOf(NullPointerException.class);
    }

    private static ArtifactRevision revision(Map<String, String> inputVersions) {
        return ArtifactRevision.create(
                ArtifactType.PRD,
                ArtifactVersion.parse("PRD-v1.1"),
                "# 示例 PRD\n\n<script>alert(1)</script>\n[安全](https://example.com)",
                inputVersions,
                ArtifactAuthor.PRD_AUTHOR_AGENT,
                "修订",
                NOW);
    }

    private static WorkflowInstance instance(String boundBaselineVersion) {
        return WorkflowInstance.rehydrate(new WorkflowSnapshot(
                UUID.randomUUID(),
                "project-1",
                "TPL-v1.0",
                WorkflowState.EXPORTED,
                5,
                1,
                1,
                0,
                0,
                0,
                0,
                boundBaselineVersion,
                null,
                null,
                null,
                null,
                "PRD-v1.1",
                "export-1",
                9));
    }
}
