package io.throughline.web.api.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * 审计查询响应 DTO：只暴露谁在何时基于哪个版本做了什么，不含完整业务正文。
 */
public final class AuditResponses {

    private AuditResponses() {
    }

    /**
     * 一条高权限动作审计记录。
     *
     * @param action          动作编码
     * @param actorId         操作人
     * @param actorRole       操作人角色
     * @param resourceVersion 基于的资源版本
     * @param idempotencyKey  命令幂等键
     * @param workflowId      所属工作流
     * @param occurredAt      发生时间
     */
    public record Entry(
            String action,
            String actorId,
            String actorRole,
            String resourceVersion,
            String idempotencyKey,
            UUID workflowId,
            Instant occurredAt) {
    }
}
