package io.throughline.springai.tools;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Objects;

/**
 * 只读 MCP 协议处理器：实现 JSON-RPC 2.0 的 {@code initialize}、{@code ping}、
 * {@code tools/list} 与 {@code tools/call}。
 *
 * <p>不注册 Spring AI 自动配置的工具回调或 Agent 循环，仅将白名单工具暴露给外部 MCP 客户端；
 * 所有工具执行都经 {@link ReadOnlyToolGateway} 完成权限、参数、限流与审计检查。
 */
public final class McpJsonRpcHandler {

    public static final String PROTOCOL_VERSION = "2025-06-18";

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int PARSE_ERROR = -32700;
    private static final int INVALID_REQUEST = -32600;
    private static final int METHOD_NOT_FOUND = -32601;
    private static final int INVALID_PARAMS = -32602;

    private final ReadOnlyToolGateway gateway;
    private final ReadOnlyToolCatalog catalog;

    public McpJsonRpcHandler(ReadOnlyToolGateway gateway, ReadOnlyToolCatalog catalog) {
        this.gateway = Objects.requireNonNull(gateway, "gateway");
        this.catalog = Objects.requireNonNull(catalog, "catalog");
    }

    /**
     * HTTP 响应。
     *
     * @param status HTTP 状态码
     * @param body   响应 JSON；通知类请求为空字符串
     */
    public record JsonRpcHttpResponse(int status, String body) {
    }

    /** 处理一条 JSON-RPC 消息。 */
    public JsonRpcHttpResponse handle(ToolCallContext context, String payload) {
        Objects.requireNonNull(context, "context");
        JsonNode request;
        try {
            request = MAPPER.readTree(payload == null ? "" : payload);
        } catch (JsonProcessingException e) {
            return json(200, error(null, PARSE_ERROR, "无法解析 JSON 请求"));
        }
        if (request == null || !request.isObject()) {
            return json(200, error(null, INVALID_REQUEST, "请求必须是 JSON 对象"));
        }
        JsonNode id = request.get("id");
        boolean hasId = id != null && !id.isNull();
        JsonNode jsonrpc = request.get("jsonrpc");
        JsonNode methodNode = request.get("method");
        if (jsonrpc == null || !jsonrpc.isTextual() || !"2.0".equals(jsonrpc.asText())
                || methodNode == null || !methodNode.isTextual() || methodNode.asText().isBlank()) {
            return json(200, error(id, INVALID_REQUEST, "非法的 JSON-RPC 2.0 请求"));
        }
        String method = methodNode.asText();
        if (!hasId) {
            // JSON-RPC 通知（例如 notifications/initialized）不需要响应体。
            return new JsonRpcHttpResponse(202, "");
        }
        return switch (method) {
            case "initialize" -> json(200, result(id, initializeResult()));
            case "ping" -> json(200, result(id, MAPPER.createObjectNode()));
            case "tools/list" -> json(200, result(id, toolsListResult()));
            case "tools/call" -> handleToolCall(context, id, request.get("params"));
            default -> json(200, error(id, METHOD_NOT_FOUND, "未知方法：" + method));
        };
    }

    private ObjectNode initializeResult() {
        ObjectNode result = MAPPER.createObjectNode();
        result.put("protocolVersion", PROTOCOL_VERSION);
        ObjectNode capabilities = result.putObject("capabilities");
        capabilities.putObject("tools");
        ObjectNode serverInfo = result.putObject("serverInfo");
        serverInfo.put("name", "throughline-mcp");
        serverInfo.put("version", "0.1.0");
        ObjectNode instructions = result.putObject("instructions");
        instructions.put("readOnly", true);
        return result;
    }

    private ObjectNode toolsListResult() {
        ObjectNode result = MAPPER.createObjectNode();
        ArrayNode tools = result.putArray("tools");
        for (ToolDefinition definition : catalog.definitions()) {
            ObjectNode tool = tools.addObject();
            tool.put("name", definition.name());
            tool.put("description", definition.description());
            tool.set("inputSchema", definition.inputSchema());
        }
        return result;
    }

    private JsonRpcHttpResponse handleToolCall(ToolCallContext context, JsonNode id, JsonNode params) {
        if (params == null || !params.isObject()) {
            return json(200, error(id, INVALID_PARAMS, "tools/call 需要 params 对象"));
        }
        JsonNode nameNode = params.get("name");
        if (nameNode == null || !nameNode.isTextual() || nameNode.asText().isBlank()) {
            return json(200, error(id, INVALID_PARAMS, "tools/call 缺少工具名 name"));
        }
        JsonNode arguments = params.get("arguments");
        if (arguments != null && !arguments.isNull() && !arguments.isObject()) {
            return json(200, error(id, INVALID_PARAMS, "tools/call 的 arguments 必须是对象"));
        }
        try {
            JsonNode toolResult = gateway.execute(context, nameNode.asText(), arguments);
            ObjectNode result = MAPPER.createObjectNode();
            ArrayNode content = result.putArray("content");
            ObjectNode text = content.addObject();
            text.put("type", "text");
            text.put("text", MAPPER.writeValueAsString(toolResult));
            result.put("isError", false);
            return json(200, result(id, result));
        } catch (ToolException e) {
            ObjectNode result = MAPPER.createObjectNode();
            ArrayNode content = result.putArray("content");
            ObjectNode text = content.addObject();
            text.put("type", "text");
            text.put("text", "[" + e.code() + "] " + e.getMessage());
            result.put("isError", true);
            return json(200, result(id, result));
        } catch (JsonProcessingException e) {
            return json(200, error(id, INVALID_REQUEST, "工具结果序列化失败"));
        }
    }

    private static ObjectNode result(JsonNode id, JsonNode result) {
        ObjectNode response = MAPPER.createObjectNode();
        response.put("jsonrpc", "2.0");
        response.set("id", id == null ? MAPPER.nullNode() : id);
        response.set("result", result);
        return response;
    }

    private static ObjectNode error(JsonNode id, int code, String message) {
        ObjectNode response = MAPPER.createObjectNode();
        response.put("jsonrpc", "2.0");
        response.set("id", id == null || id.isNull() ? MAPPER.nullNode() : id);
        ObjectNode error = response.putObject("error");
        error.put("code", code);
        error.put("message", message);
        return response;
    }

    private static JsonRpcHttpResponse json(int status, JsonNode node) {
        try {
            return new JsonRpcHttpResponse(status, MAPPER.writeValueAsString(node));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("JSON-RPC 响应序列化失败", e);
        }
    }
}
