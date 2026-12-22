package io.throughline.application.context;

import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.Decision;
import io.throughline.artifact.ExpertConsultation;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.TemplateVersion;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * 上下文组装器的全部可用材料（技术方案 §9.3）。
 *
 * <p>材料本身不做裁剪；每个角色能拿到什么由 {@link ContextAssembler} 决定。
 * 编写与评审隔离靠组装器保证：评审输入包不包含 {@code clarificationExchanges}、
 * {@code consultations} 与 {@code authorPrivateNotes}。
 *
 * @param workflowId             工作流标识
 * @param projectId              项目标识
 * @param templateVersion        工作流快照的模板版本
 * @param boundBaselineVersion   工作流绑定的冻结需求基线版本
 * @param brief                  原始需求
 * @param clarificationExchanges 澄清问答历史
 * @param baselines              全部需求基线版本
 * @param template               快照版本的模板包，缺失时为空
 * @param latestPrd              最新 PRD 修订，没有时为空
 * @param openFindings           全部版本中仍未关闭的评审问题
 * @param consultations          全部专家咨询记录
 * @param decisions              全部用户决策
 * @param authorPrivateNotes     作者私有上下文，只允许作者侧角色使用
 */
public record ContextMaterial(
        UUID workflowId,
        String projectId,
        String templateVersion,
        String boundBaselineVersion,
        ProjectBrief brief,
        List<ClarificationExchange> clarificationExchanges,
        List<RequirementBaseline> baselines,
        TemplateVersion template,
        ArtifactRevision latestPrd,
        List<VersionedFinding> openFindings,
        List<ExpertConsultation> consultations,
        List<Decision> decisions,
        List<String> authorPrivateNotes) {

    public ContextMaterial {
        Objects.requireNonNull(workflowId, "workflowId");
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(templateVersion, "templateVersion");
        clarificationExchanges = copy(clarificationExchanges);
        baselines = copy(baselines);
        openFindings = copy(openFindings);
        consultations = copy(consultations);
        decisions = copy(decisions);
        authorPrivateNotes = copy(authorPrivateNotes);
    }

    /** 已批准的用户决策。 */
    public List<Decision> approvedDecisions() {
        return decisions.stream().filter(Decision::isApproved).toList();
    }

    /** 绑定版本的冻结需求基线。 */
    public Optional<RequirementBaseline> boundBaseline() {
        if (boundBaselineVersion == null) {
            return Optional.empty();
        }
        return baselines.stream()
                .filter(baseline -> baseline.version().toString().equals(boundBaselineVersion))
                .findFirst();
    }

    /** 最新一个需求基线版本（候选或冻结）。 */
    public Optional<RequirementBaseline> latestBaseline() {
        return baselines.isEmpty() ? Optional.empty() : Optional.of(baselines.get(baselines.size() - 1));
    }

    private static <T> List<T> copy(List<T> values) {
        return values == null ? List.of() : List.copyOf(values);
    }
}
