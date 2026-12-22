package io.throughline.web.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.throughline.application.security.Actor;
import io.throughline.application.security.ProjectPermissionChecker;
import io.throughline.external.HandoffPackage;
import io.throughline.external.HandoffService;
import io.throughline.external.ImportedHandoff;
import io.throughline.web.api.dto.HandoffRequests;
import io.throughline.web.api.dto.HandoffResponses;
import io.throughline.web.api.error.ResourceNotFoundException;
import io.throughline.web.api.security.ActorResolver;
import io.throughline.workflow.ActorRole;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 半自动交接包导入端点（技术方案 §11.3）。
 *
 * <p>WorkBuddy 连接器启用时装配 {@link HandoffService}；导入前校验项目权限与载荷为 JSON 对象，
 * 导入后保留输入摘要、操作人与时间并写入 HANDOFF_IMPORT 审计记录（同任务重复导入不重复审计）。
 */
@RestController
@RequestMapping("/api/handoffs")
public class HandoffController {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final ObjectProvider<HandoffService> handoffs;
    private final ProjectPermissionChecker permissions;
    private final ActorResolver actors;
    private final Clock clock;

    public HandoffController(
            ObjectProvider<HandoffService> handoffs,
            ProjectPermissionChecker permissions,
            ActorResolver actors,
            Clock clock) {
        this.handoffs = handoffs;
        this.permissions = permissions;
        this.actors = actors;
        this.clock = clock;
    }

    /** 导入人工完成的交接结果。 */
    @PostMapping("/{packageId}/import")
    public ResponseEntity<HandoffResponses.Imported> importResult(
            @PathVariable String packageId,
            @RequestBody HandoffRequests.ImportResult request,
            HttpServletRequest httpRequest) {
        Actor actor = actors.resolve(httpRequest);
        HandoffService service = handoffs.getIfAvailable(() -> {
            throw new IllegalStateException("交接包导入未启用：请先启用 WorkBuddy 连接器");
        });
        HandoffPackage handoff = service.findPackage(packageId)
                .orElseThrow(() -> new ResourceNotFoundException("交接包不存在：" + packageId));
        permissions.requireRole(
                handoff.projectId(), actor.actorId(), ActorRole.PROJECT_MEMBER, ActorRole.PRODUCT_DECISION_MAKER);
        String payload = requireJsonObject(request == null ? null : request.payload());
        ImportedHandoff imported = service.importResult(packageId, payload, actor, clock.instant());
        return ResponseEntity.status(HttpStatus.CREATED).body(new HandoffResponses.Imported(
                imported.packageId(),
                imported.idempotencyKey(),
                imported.inputDigest(),
                imported.operator(),
                imported.importedAt()));
    }

    private static String requireJsonObject(String payload) {
        if (payload == null || payload.isBlank()) {
            throw new IllegalArgumentException("payload 不能为空");
        }
        try {
            JsonNode node = JSON.readTree(payload);
            if (node == null || !node.isObject()) {
                throw new IllegalArgumentException("payload 必须是 JSON 对象");
            }
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("payload 不是合法 JSON：" + e.getOriginalMessage());
        }
        return payload;
    }
}
