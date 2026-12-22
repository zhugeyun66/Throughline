package io.throughline.web.api.security;

import io.throughline.application.security.PermissionDeniedException;
import io.throughline.application.security.ProjectPermissionChecker;
import io.throughline.workflow.ActorRole;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 基于配置的项目权限骨架：项目成员 / 产品决策人 / 模板管理员（技术方案 §15）。
 *
 * <p>默认拒绝：没有显式成员关系即视为无权限。
 */
@Component
public class ConfiguredProjectPermissionChecker implements ProjectPermissionChecker {

    private final Map<String, Map<String, ActorRole>> memberships = new HashMap<>();

    public ConfiguredProjectPermissionChecker(SecurityProperties properties) {
        for (SecurityProperties.Member member : properties.members()) {
            memberships.computeIfAbsent(member.project(), key -> new HashMap<>())
                    .put(member.actor(), member.role());
        }
    }

    @Override
    public void requireRole(String projectId, String actorId, ActorRole... allowedRoles) {
        ActorRole actual = memberships.getOrDefault(projectId, Map.of()).get(actorId);
        Set<ActorRole> allowed = allowedRoles.length == 0
                ? EnumSet.noneOf(ActorRole.class)
                : EnumSet.copyOf(Arrays.asList(allowedRoles));
        if (actual == null || !allowed.contains(actual)) {
            throw new PermissionDeniedException(
                    projectId, actorId, allowed.stream().map(Enum::name).collect(Collectors.joining(", ")));
        }
    }
}
