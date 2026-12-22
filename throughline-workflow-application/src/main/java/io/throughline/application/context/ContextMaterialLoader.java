package io.throughline.application.context;

import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.port.TemplateCatalog;
import io.throughline.artifact.ArtifactType;
import io.throughline.workflow.WorkflowInstance;
import java.util.List;
import java.util.Objects;

/**
 * 从只读端口装载上下文组装材料。
 *
 * <p>材料不做裁剪；角色可见范围由 {@link ContextAssembler} 决定。
 * 作者私有上下文由 AgentScope 会话承载（M6），应用层不落库，这里恒为空。
 */
public final class ContextMaterialLoader {

    private ContextMaterialLoader() {
    }

    public static ContextMaterial load(
            ProjectStatePort state, TemplateCatalog templates, WorkflowInstance instance) {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(templates, "templates");
        Objects.requireNonNull(instance, "instance");
        String projectId = instance.projectId();
        return new ContextMaterial(
                instance.id(),
                projectId,
                instance.templateVersion(),
                instance.boundBaselineVersion(),
                state.brief(projectId).orElse(null),
                state.clarificationExchanges(projectId),
                state.baselines(projectId),
                templates.find(instance.templateVersion()).orElse(null),
                state.latestRevision(projectId, ArtifactType.PRD).orElse(null),
                state.openFindings(projectId),
                state.consultations(projectId),
                state.decisions(projectId),
                List.of());
    }
}
