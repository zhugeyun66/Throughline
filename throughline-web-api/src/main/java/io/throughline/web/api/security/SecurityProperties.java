package io.throughline.web.api.security;

import io.throughline.workflow.ActorRole;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 权限骨架配置（技术方案 §15）。
 *
 * <p>M7 用配置描述项目成员与角色；生产化阶段由企业 SSO / OIDC 提供同一份成员关系。
 *
 * @param members 项目成员列表
 */
@ConfigurationProperties(prefix = "throughline.security")
public record SecurityProperties(List<Member> members) {

    /**
     * 一条成员关系。
     *
     * @param project 项目标识
     * @param actor   身份标识
     * @param role    角色
     */
    public record Member(String project, String actor, ActorRole role) {
    }

    public SecurityProperties {
        members = members == null ? List.of() : List.copyOf(members);
    }
}
