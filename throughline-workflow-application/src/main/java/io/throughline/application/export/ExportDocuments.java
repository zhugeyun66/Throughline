package io.throughline.application.export;

import io.throughline.artifact.ArtifactRevision;
import io.throughline.template.export.ExportMetadata;
import io.throughline.template.export.PrdMarkdownExporter;
import io.throughline.workflow.WorkflowInstance;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/**
 * 导出文档装配：从工作流快照与 PRD 修订收集可追溯版本信息，调用确定性导出器渲染。
 */
public final class ExportDocuments {

    private static final String UNKNOWN = "未记录";

    private ExportDocuments() {
    }

    /** 组装可追溯版本信息：PRD 版本、绑定需求基线、模板版本、导出时间与内容哈希。 */
    public static ExportMetadata metadata(
            WorkflowInstance instance, ArtifactRevision prdRevision, Instant exportedAt) {
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(prdRevision, "prdRevision");
        Objects.requireNonNull(exportedAt, "exportedAt");
        Map<String, String> inputs = prdRevision.inputVersions();
        String baseline = firstText(instance.boundBaselineVersion(), inputs.get("requirementBaseline"), UNKNOWN);
        String template = firstText(instance.templateVersion(), inputs.get("template"), UNKNOWN);
        return new ExportMetadata(
                prdRevision.version(), baseline, template, exportedAt, prdRevision.sha256().hex());
    }

    /** 渲染干净的 PRD Markdown 导出文件；渲染失败时由调用方决定回滚或报错。 */
    public static String renderPrd(WorkflowInstance instance, ArtifactRevision prdRevision, Instant exportedAt) {
        return PrdMarkdownExporter.export(prdRevision.content(), metadata(instance, prdRevision, exportedAt));
    }

    private static String firstText(String primary, String fallback, String defaultValue) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        if (fallback != null && !fallback.isBlank()) {
            return fallback;
        }
        return defaultValue;
    }
}
