package io.throughline.web.api;

import io.throughline.application.security.Actor;
import io.throughline.application.security.AuditQueryPort;
import io.throughline.application.security.ProjectPermissionChecker;
import io.throughline.web.api.dto.AuditResponses;
import io.throughline.web.api.security.ActorResolver;
import io.throughline.workflow.ActorRole;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 合规审计查询：只允许产品决策人读取本项目的审计记录（技术方案 §15）。
 */
@RestController
@RequestMapping("/api/projects/{projectId}/audit")
public class AuditController {

    private final AuditQueryPort audits;
    private final ProjectPermissionChecker permissions;
    private final ActorResolver actors;

    public AuditController(AuditQueryPort audits, ProjectPermissionChecker permissions, ActorResolver actors) {
        this.audits = audits;
        this.permissions = permissions;
        this.actors = actors;
    }

    /** 按发生时间升序返回项目审计记录。 */
    @GetMapping
    public List<AuditResponses.Entry> list(@PathVariable String projectId, HttpServletRequest httpRequest) {
        Actor actor = actors.resolve(httpRequest);
        permissions.requireRole(projectId, actor.actorId(), ActorRole.PRODUCT_DECISION_MAKER);
        return audits.findByProject(projectId).stream()
                .map(entry -> new AuditResponses.Entry(
                        entry.action(),
                        entry.actorId(),
                        entry.actorRole().name(),
                        entry.resourceVersion(),
                        entry.idempotencyKey(),
                        entry.workflowId(),
                        entry.occurredAt()))
                .toList();
    }
}
