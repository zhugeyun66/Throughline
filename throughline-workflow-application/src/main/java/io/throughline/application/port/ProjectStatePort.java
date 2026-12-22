package io.throughline.application.port;

import io.throughline.application.context.ClarificationExchange;
import io.throughline.application.context.ProjectBrief;
import io.throughline.application.context.VersionedFinding;
import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.Decision;
import io.throughline.artifact.ExpertConsultation;
import io.throughline.artifact.PrdCoverage;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.ReviewFinding;
import io.throughline.workflow.WorkflowInstance;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 项目状态读取端口：上下文组装与门禁计算所需的只读视图。
 *
 * <p>只读，不写任何数据；写入统一走 {@link StepCommitPort}。
 */
public interface ProjectStatePort {

    Optional<WorkflowInstance> workflow(UUID workflowId);

    Optional<ProjectBrief> brief(String projectId);

    /** 全部需求基线版本，按版本升序。 */
    List<RequirementBaseline> baselines(String projectId);

    /** 指定类型产物的最新修订。 */
    Optional<ArtifactRevision> latestRevision(String projectId, ArtifactType type);

    /** 指定类型产物的全部修订，按创建顺序。 */
    List<ArtifactRevision> revisions(String projectId, ArtifactType type);

    /** 指定 PRD 版本的覆盖关系。 */
    Optional<PrdCoverage> coverage(String projectId, ArtifactVersion prdVersion);

    /** 全部 PRD 版本中仍未关闭的评审问题。 */
    List<VersionedFinding> openFindings(String projectId);

    /** 指定 PRD 版本的评审问题。 */
    List<ReviewFinding> findings(String projectId, ArtifactVersion prdVersion);

    List<ExpertConsultation> consultations(String projectId);

    List<Decision> decisions(String projectId);

    List<ClarificationExchange> clarificationExchanges(String projectId);
}
