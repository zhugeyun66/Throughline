package io.throughline.web.api.query;

import io.throughline.application.export.ExportDocuments;
import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.port.WorkflowEventStream;
import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.ReviewFinding;
import io.throughline.template.export.ExportMetadata;
import io.throughline.template.export.ReviewSummaryExporter;
import io.throughline.web.api.error.WorkflowNotFoundException;
import io.throughline.workflow.WorkflowCommandType;
import io.throughline.workflow.WorkflowEvent;
import io.throughline.workflow.WorkflowInstance;
import io.throughline.workflow.WorkflowState;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * 导出文档查询：仅对已确认导出的工作流提供干净的 PRD Markdown 与单独的评审摘要
 * （技术方案 §7.8）。
 *
 * <p>导出时间是持久化的 {@code PRD_EXPORTED} 事件时间，因此重复下载内容一致；
 * 渲染是确定性的，不包含内部讨论、Agent 私有推理或未批准专家意见正文。
 */
@Service
public class ExportDocumentService {

    private final ProjectStatePort state;
    private final WorkflowEventStream events;
    private final Clock clock;

    public ExportDocumentService(ProjectStatePort state, WorkflowEventStream events, Clock clock) {
        this.state = state;
        this.events = events;
        this.clock = clock;
    }

    /**
     * 一份导出文件。
     *
     * @param version  PRD 版本
     * @param fileName 下载文件名
     * @param markdown 文件内容
     */
    public record Document(String version, String fileName, String markdown) {
    }

    /** 渲染已导出的 PRD Markdown。 */
    public Document prd(UUID workflowId) {
        Exported exported = requireExported(workflowId);
        String markdown = ExportDocuments.renderPrd(exported.instance(), exported.prd(), exported.exportedAt());
        return new Document(exported.prd().version().toString(), exported.prd().version() + ".md", markdown);
    }

    /** 单独渲染评审摘要（评审问题与用户决策），不混入 PRD 导出文件。 */
    public Document reviewSummary(UUID workflowId) {
        Exported exported = requireExported(workflowId);
        WorkflowInstance instance = exported.instance();
        String projectId = instance.projectId();
        Map<ArtifactVersion, List<ReviewFinding>> findingsByVersion = new LinkedHashMap<>();
        for (ArtifactRevision revision : state.revisions(projectId, ArtifactType.PRD)) {
            findingsByVersion.computeIfAbsent(
                    revision.version(), prdVersion -> state.findings(projectId, prdVersion));
        }
        ExportMetadata metadata = ExportDocuments.metadata(instance, exported.prd(), exported.exportedAt());
        String markdown = ReviewSummaryExporter.render(new ReviewSummaryExporter.Input(
                metadata.prdVersion(),
                metadata.requirementBaselineVersion(),
                metadata.templateVersion(),
                metadata.exportedAt(),
                findingsByVersion,
                state.decisions(projectId)));
        String version = exported.prd().version().toString();
        return new Document(version, version + "-review-summary.md", markdown);
    }

    private record Exported(WorkflowInstance instance, ArtifactRevision prd, Instant exportedAt) {
    }

    private Exported requireExported(UUID workflowId) {
        WorkflowInstance instance = state.workflow(workflowId)
                .orElseThrow(() -> new WorkflowNotFoundException(workflowId));
        if (instance.state() != WorkflowState.EXPORTED || instance.exportedPrdVersion() == null) {
            throw new IllegalStateException("工作流尚未确认导出，当前状态：" + instance.state());
        }
        ArtifactRevision prd = state.revisions(instance.projectId(), ArtifactType.PRD).stream()
                .filter(revision -> revision.version().toString().equals(instance.exportedPrdVersion()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("找不到已导出的 PRD 修订：" + instance.exportedPrdVersion()));
        return new Exported(instance, prd, exportedAt(workflowId));
    }

    private Instant exportedAt(UUID workflowId) {
        Instant exportedAt = null;
        for (WorkflowEvent event : events.findAfter(workflowId, 0)) {
            if (event.command() == WorkflowCommandType.EXPORT_PRD && event.toState() == WorkflowState.EXPORTED) {
                exportedAt = event.occurredAt();
            }
        }
        return exportedAt == null ? clock.instant() : exportedAt;
    }
}
