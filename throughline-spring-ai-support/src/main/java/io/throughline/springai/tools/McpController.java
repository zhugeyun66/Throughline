package io.throughline.springai.tools;

import io.throughline.workflow.ActorRole;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * MCP 只读端点 {@code POST /mcp}（仅在 {@code throughline.ai.enabled} 且
 * {@code throughline.ai.tools.enabled} 同时为 true 时注册）。
 *
 * <p>调用身份来自 {@code X-Actor-Id} / {@code X-Actor-Role}，项目范围来自 {@code X-Project-Id}；
 * 这些头由可信网关解析，工具参数不能覆盖身份与项目范围。
 */
@RestController
public class McpController {

    public static final String ACTOR_ID_HEADER = "X-Actor-Id";
    public static final String ACTOR_ROLE_HEADER = "X-Actor-Role";
    public static final String PROJECT_HEADER = "X-Project-Id";
    public static final String REQUEST_ID_HEADER = "X-Request-Id";

    private final McpJsonRpcHandler handler;

    public McpController(McpJsonRpcHandler handler) {
        this.handler = handler;
    }

    @PostMapping(path = "/mcp", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> handle(
            @RequestBody(required = false) String body, HttpServletRequest request) {
        String actorId = request.getHeader(ACTOR_ID_HEADER);
        String roleHeader = request.getHeader(ACTOR_ROLE_HEADER);
        if (actorId == null || actorId.isBlank() || roleHeader == null || roleHeader.isBlank()) {
            return unauthorized();
        }
        ActorRole role;
        try {
            role = ActorRole.valueOf(roleHeader.trim());
        } catch (IllegalArgumentException e) {
            return unauthorized();
        }
        if (role == ActorRole.SYSTEM) {
            return unauthorized();
        }
        String projectId = request.getHeader(PROJECT_HEADER);
        if (projectId == null || projectId.isBlank()) {
            return ResponseEntity.status(400)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("{\"code\":\"INVALID_REQUEST\",\"message\":\"缺少 X-Project-Id 请求头\"}");
        }
        String requestId = request.getHeader(REQUEST_ID_HEADER);
        if (requestId == null || requestId.isBlank()) {
            requestId = UUID.randomUUID().toString();
        }
        ToolCallContext context =
                new ToolCallContext(actorId.trim(), role, projectId.trim(), requestId.trim());
        McpJsonRpcHandler.JsonRpcHttpResponse response = handler.handle(context, body == null ? "" : body);
        if (response.status() == 202) {
            return ResponseEntity.status(202).build();
        }
        return ResponseEntity.status(response.status())
                .contentType(MediaType.APPLICATION_JSON)
                .body(response.body());
    }

    private static ResponseEntity<String> unauthorized() {
        return ResponseEntity.status(401)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"code\":\"UNAUTHORIZED\",\"message\":\"缺少或非法的 X-Actor-Id / X-Actor-Role\"}");
    }
}
