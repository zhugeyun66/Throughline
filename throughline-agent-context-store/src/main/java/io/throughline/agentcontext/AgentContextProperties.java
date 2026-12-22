package io.throughline.agentcontext;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 上下文存储的独立数据源配置（技术方案 §9.4 存储隔离）。
 *
 * <p>默认与业务库共用实例，但使用独立 schema、独立迁移位置与独立连接池；
 * 写入压力或合规要求变化时可以指向独立实例。
 *
 * @param url         JDBC URL
 * @param username    用户名
 * @param password    密码
 * @param maxPoolSize 连接池上限
 */
@ConfigurationProperties(prefix = "throughline.agent-context")
public record AgentContextProperties(String url, String username, String password, Integer maxPoolSize) {

    public AgentContextProperties {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("throughline.agent-context.url 不能为空");
        }
        maxPoolSize = maxPoolSize == null || maxPoolSize < 1 ? 4 : maxPoolSize;
    }
}
