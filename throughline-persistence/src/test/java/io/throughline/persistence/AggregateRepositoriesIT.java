package io.throughline.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import io.throughline.artifact.AgentRun;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.Decision;
import io.throughline.artifact.ExpertConsultation;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.RequirementItem;
import io.throughline.artifact.ReviewFinding;
import io.throughline.persistence.artifact.AgentRunRepository;
import io.throughline.persistence.artifact.DecisionRepository;
import io.throughline.persistence.artifact.ExpertConsultationRepository;
import io.throughline.persistence.artifact.RequirementBaselineRepository;
import io.throughline.persistence.artifact.ReviewFindingRepository;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.ConsultationTrigger;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class AggregateRepositoriesIT extends AbstractPersistenceIT {

    private static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");
    private static final Instant LATER = NOW.plusSeconds(60);

    @Autowired
    private RequirementBaselineRepository baselineRepository;

    @Autowired
    private ReviewFindingRepository findingRepository;

    @Autowired
    private ExpertConsultationRepository consultationRepository;

    @Autowired
    private DecisionRepository decisionRepository;

    @Autowired
    private AgentRunRepository agentRunRepository;

    @Test
    void requirementBaselineAndItemsRoundTrip() {
        ArtifactVersion version = ArtifactVersion.of(
                io.throughline.artifact.ArtifactType.REQUIREMENT_BASELINE, 1, 0);
        RequirementBaseline candidate = RequirementBaseline.candidate(version, items(), NOW);

        baselineRepository.save("project-1", candidate);
        RequirementBaseline loaded = baselineRepository.find("project-1", version).orElseThrow();
        RequirementBaseline frozen = candidate.freeze();
        baselineRepository.save("project-1", frozen);
        RequirementBaseline reloaded = baselineRepository.find("project-1", version).orElseThrow();

        assertThat(loaded.status()).isEqualTo(RequirementBaseline.Status.CANDIDATE);
        assertThat(loaded.sha256()).isEqualTo(candidate.sha256());
        assertThat(loaded.items()).containsExactlyInAnyOrderElementsOf(items());
        assertThat(reloaded.status()).isEqualTo(RequirementBaseline.Status.FROZEN);
        assertThat(reloaded.items()).hasSize(3);
        assertThat(baselineRepository.findVersions("project-1")).containsExactly(version);
        assertThat(baselineRepository.find("project-2", version)).isEmpty();
    }

    @Test
    void reviewFindingStatusUpdateIsPersisted() {
        ArtifactVersion prd = ArtifactVersion.of(io.throughline.artifact.ArtifactType.PRD, 1, 0);
        ReviewFinding open = ReviewFinding.open(
                "R-1", ReviewFinding.Type.MISSING_COVERAGE, ReviewFinding.Severity.BLOCKER, Set.of("F-1"),
                "PRD §3.2", "缺少异常分支", "补充异常分支", NOW);

        findingRepository.save("project-1", prd, open);
        ReviewFinding resolved = open.resolve("已补充异常分支", LATER);
        findingRepository.save("project-1", prd, resolved);
        ReviewFinding loaded = findingRepository.find("project-1", prd, "R-1").orElseThrow();

        assertThat(loaded.status()).isEqualTo(ReviewFinding.Status.RESOLVED);
        assertThat(loaded.resolution()).isEqualTo("已补充异常分支");
        assertThat(loaded.prdEvidence()).isEqualTo("PRD §3.2");
        assertThat(loaded.relatedRequirementIds()).containsExactly("F-1");
        assertThat(findingRepository.findByPrdVersion("project-1", prd)).hasSize(1);
    }

    @Test
    void expertConsultationHistoryRoundTrips() {
        ExpertConsultation created = ExpertConsultation.create(
                "C-1", ConsultationTrigger.PRE_DRAFT, "起草前会诊", "流程是否完整？", "补充异常分支", "历史经验",
                "范围可能扩大", Set.of("F-1"), Set.of("functional_requirements"), true, NOW);

        consultationRepository.save("project-1", created);
        ExpertConsultation decided = created.needsUserDecision("涉及新增功能", LATER);
        consultationRepository.save("project-1", decided);
        ExpertConsultation loaded = consultationRepository.find("project-1", "C-1").orElseThrow();

        assertThat(loaded.history()).hasSize(2);
        assertThat(loaded.disposition()).isEqualTo(ExpertConsultation.Disposition.NEEDS_USER_DECISION);
        assertThat(loaded.introducesNewDecision()).isTrue();
        assertThat(loaded.relatedSectionKeys()).containsExactly("functional_requirements");
        assertThat(consultationRepository.findByProject("project-1")).hasSize(1);
    }

    @Test
    void decisionApprovalRoundTripsAndPendingQueryWorks() {
        Decision pending = Decision.pending(
                "D-1", Decision.Type.RISK_ACCEPTANCE, "接受性能风险", "已评估影响", Set.of("N-1"), null, NOW);
        decisionRepository.save("project-1", pending);

        assertThat(decisionRepository.findPending("project-1")).extracting(Decision::decisionId).containsExactly("D-1");

        Decision approved = pending.approve(ActorRole.PRODUCT_DECISION_MAKER, "product-owner", LATER);
        decisionRepository.save("project-1", approved);
        Decision loaded = decisionRepository.find("project-1", "D-1").orElseThrow();

        assertThat(loaded.status()).isEqualTo(Decision.Status.APPROVED);
        assertThat(loaded.decidedBy()).isEqualTo("product-owner");
        assertThat(loaded.decidedByRole()).isEqualTo(ActorRole.PRODUCT_DECISION_MAKER);
        assertThat(loaded.decidedAt()).isEqualTo(LATER);
        assertThat(decisionRepository.findPending("project-1")).isEmpty();
    }

    @Test
    void agentRunLifecycleRoundTrips() {
        UUID runId = UUID.randomUUID();
        AgentRun pending = AgentRun.pending(
                runId, AgentRun.Role.PRD_AUTHOR, "run-key-1", java.util.Map.of("template", "TPL-v1.0"), "冻结需求", NOW);
        agentRunRepository.save("project-1", pending);
        AgentRun succeeded = pending.start(LATER).succeed("PRD 候选稿", 1200, 3400, new BigDecimal("0.42"), LATER);
        agentRunRepository.save("project-1", succeeded);

        AgentRun loaded = agentRunRepository.find(runId).orElseThrow();
        AgentRun byKey = agentRunRepository.findByIdempotencyKey("run-key-1").orElseThrow();

        assertThat(loaded.status()).isEqualTo(AgentRun.Status.SUCCEEDED);
        assertThat(loaded.outputSummary()).isEqualTo("PRD 候选稿");
        assertThat(loaded.inputTokens()).isEqualTo(1200);
        assertThat(loaded.outputTokens()).isEqualTo(3400);
        assertThat(loaded.cost()).isEqualByComparingTo("0.42");
        assertThat(loaded.startedAt()).isEqualTo(LATER);
        assertThat(loaded.finishedAt()).isEqualTo(LATER);
        assertThat(byKey.runId()).isEqualTo(runId);
        assertThat(agentRunRepository.find(UUID.randomUUID())).isEmpty();
    }

    private static List<RequirementItem> items() {
        return List.of(
                RequirementItem.confirmed("S-1", RequirementItem.Kind.SCOPE, "本期范围"),
                RequirementItem.confirmed("N-1", RequirementItem.Kind.NON_GOAL, "非目标"),
                RequirementItem.functional(
                        "F-1",
                        "用户登录",
                        RequirementItem.Source.USER_CONFIRMED,
                        new RequirementItem.AcceptanceCriterion("登录成功进入首页", true, false)));
    }
}
