package io.throughline.web.api.security;

import io.throughline.application.security.Actor;
import io.throughline.workflow.ActorRole;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/**
 * 调用身份解析：M7 骨架从请求头读取身份与角色（技术方案 §15）。
 *
 * <p>生产化阶段替换为企业 SSO / OIDC 的认证结果，接口层不变。
 */
@Component
public class ActorResolver {

    /** 身份标识请求头。 */
    public static final String ACTOR_ID_HEADER = "X-Actor-Id";

    /** 角色请求头。 */
    public static final String ACTOR_ROLE_HEADER = "X-Actor-Role";

    /** 解析调用身份；缺失或非法时抛出 {@link UnauthorizedException}。 */
    public Actor resolve(HttpServletRequest request) {
        String actorId = request.getHeader(ACTOR_ID_HEADER);
        String role = request.getHeader(ACTOR_ROLE_HEADER);
        if (actorId == null || actorId.isBlank() || role == null || role.isBlank()) {
            throw new UnauthorizedException("缺少调用身份请求头 " + ACTOR_ID_HEADER + " / " + ACTOR_ROLE_HEADER);
        }
        ActorRole actorRole;
        try {
            actorRole = ActorRole.valueOf(role);
        } catch (IllegalArgumentException e) {
            throw new UnauthorizedException("非法的角色：" + role);
        }
        if (actorRole == ActorRole.SYSTEM) {
            throw new UnauthorizedException("用户接口不接受 SYSTEM 角色");
        }
        return new Actor(actorId, actorRole);
    }
}
