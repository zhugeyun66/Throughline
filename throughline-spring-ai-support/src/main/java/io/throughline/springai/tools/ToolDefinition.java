package io.throughline.springai.tools;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;

/**
 * 工具定义：名称、说明、参数 JSON Schema、只读标记与处理器。
 *
 * @param name        工具名
 * @param description 说明
 * @param inputSchema 参数 JSON Schema
 * @param handler     处理器
 */
public record ToolDefinition(String name, String description, JsonNode inputSchema, ToolHandler handler) {

    public ToolDefinition {
        if (name == null || !name.matches("[a-z][a-z0-9_]{2,60}")) {
            throw new IllegalArgumentException("工具名非法：" + name);
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("工具说明不能为空");
        }
        Objects.requireNonNull(inputSchema, "inputSchema");
        if (!inputSchema.isObject()) {
            throw new IllegalArgumentException("工具参数 Schema 必须是 JSON 对象");
        }
        Objects.requireNonNull(handler, "handler");
    }
}
