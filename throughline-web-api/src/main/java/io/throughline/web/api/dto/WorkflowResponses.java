package io.throughline.web.api.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 查询响应 DTO：只暴露界面需要的字段，不暴露领域实体（技术方案 §14.1）。
 */
public final class WorkflowResponses {

    private WorkflowResponses() {
    }

    /**
     * 工作流概览。
     *
     * @param workflowId            工作流标识
     * @param projectId             项目标识
     * @param state                 当前状态
     * @param waitingForUser        是否等待用户处理
     * @param failed                是否技术失败
     * @param version               乐观锁版本
     * @param templateVersion       快照的模板版本
     * @param boundBaselineVersion  绑定的需求基线版本
     * @param exportedPrdVersion    已导出的 PRD 版本
     * @param failureCode           失败编码
     * @param counters              循环计数
     * @param lastEventSequence     最大事件序号
     */
    public record WorkflowSummary(
            UUID workflowId,
            String projectId,
            String state,
            boolean waitingForUser,
            boolean failed,
            long version,
            String templateVersion,
            String boundBaselineVersion,
            String exportedPrdVersion,
            String failureCode,
            Map<String, Integer> counters,
            long lastEventSequence) {
    }

    /**
     * 产物与修订。
     *
     * @param type          产物类型
     * @param revisions     修订列表
     * @param latestContent 最新修订内容
     */
    public record Artifact(String type, List<Revision> revisions, String latestContent) {
    }

    /**
     * 一条产物修订。
     *
     * @param version       版本
     * @param sha256        内容哈希
     * @param author        作者
     * @param changeReason  变更原因
     * @param inputVersions 输入版本引用
     * @param createdAt     创建时间
     */
    public record Revision(
            String version,
            String sha256,
            String author,
            String changeReason,
            Map<String, String> inputVersions,
            Instant createdAt) {
    }

    /**
     * 一条评审问题。
     *
     * @param findingId             问题编号
     * @param prdVersion            所属 PRD 版本
     * @param type                  问题类型
     * @param severity              严重程度
     * @param status                状态
     * @param description           说明
     * @param prdEvidence           PRD 依据
     * @param suggestion            修订建议
     * @param resolution            处理结论（已解决、撤回或申辩时）
     * @param relatedRequirementIds 关联需求编号
     */
    public record Finding(
            String findingId,
            String prdVersion,
            String type,
            String severity,
            String status,
            String description,
            String prdEvidence,
            String suggestion,
            String resolution,
            Set<String> relatedRequirementIds) {
    }

    /**
     * 一条用户决策。
     *
     * @param decisionId            决策编号
     * @param type                  决策类型
     * @param summary               摘要
     * @param rationale             依据
     * @param status                状态
     * @param relatedRequirementIds 关联需求编号
     * @param relatedConsultationId 关联咨询编号
     */
    public record Decision(
            String decisionId,
            String type,
            String summary,
            String rationale,
            String status,
            Set<String> relatedRequirementIds,
            String relatedConsultationId) {
    }

    /**
     * 一次澄清问答（界面中栏对话与右栏收件箱的待回答问题）。
     *
     * @param exchangeId      问答编号（回答时作为 answers 的键）
     * @param questionId      问题编号
     * @param question        问题
     * @param reason          提问原因
     * @param options         可选项
     * @param impact          不回答的影响
     * @param recommendation  推荐项
     * @param allowsUndecided 是否支持“暂不确定”
     * @param answer          用户回答，未回答时为 null
     * @param answeredBy      回答人
     * @param askedAt         提问时间
     * @param answeredAt      回答时间
     * @param answered        是否已回答
     */
    public record Clarification(
            String exchangeId,
            String questionId,
            String question,
            String reason,
            List<String> options,
            String impact,
            String recommendation,
            boolean allowsUndecided,
            String answer,
            String answeredBy,
            Instant askedAt,
            Instant answeredAt,
            boolean answered) {
    }

    /**
     * 一条工作流事件。
     *
     * @param sequence           实例内序号
     * @param type               事件类型
     * @param fromState          迁移前状态
     * @param toState            迁移后状态
     * @param command            触发命令
     * @param actor              触发角色
     * @param idempotencyKey     命令幂等键
     * @param reason             原因
     * @param manualOverrideCode 人工越过留痕
     * @param versionAfter       提交后的版本
     * @param occurredAt         事件时间
     */
    public record Event(
            long sequence,
            String type,
            String fromState,
            String toState,
            String command,
            String actor,
            String idempotencyKey,
            String reason,
            String manualOverrideCode,
            long versionAfter,
            Instant occurredAt) {
    }
}
