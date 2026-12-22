package io.throughline.springai.tools;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 只读工具处理器：入参已通过 JSON Schema 校验，返回值作为结构化 JSON 输出。
 */
@FunctionalInterface
public interface ToolHandler {

    JsonNode handle(ToolCallContext context, JsonNode arguments);
}
