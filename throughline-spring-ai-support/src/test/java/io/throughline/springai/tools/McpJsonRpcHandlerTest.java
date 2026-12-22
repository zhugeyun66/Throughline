package io.throughline.springai.tools;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.throughline.springai.support.ToolTestFixture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class McpJsonRpcHandlerTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ToolTestFixture fixture;
    private McpJsonRpcHandler handler;

    @BeforeEach
    void setUp() {
        fixture = new ToolTestFixture(100);
        handler = new McpJsonRpcHandler(fixture.gateway, fixture.catalog);
    }

    @Test
    void initializePingAndToolsListDescribeReadOnlyWhitelist() throws Exception {
        JsonNode init = body(handler.handle(fixture.member,
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\"}}"));
        assertThat(init.get("jsonrpc").asText()).isEqualTo("2.0");
        assertThat(init.get("id").asInt()).isEqualTo(1);
        assertThat(init.get("result").get("protocolVersion").asText()).isEqualTo(McpJsonRpcHandler.PROTOCOL_VERSION);
        assertThat(init.get("result").get("capabilities").has("tools")).isTrue();
        assertThat(init.get("result").get("serverInfo").get("name").asText()).isEqualTo("throughline-mcp");
        assertThat(init.get("result").get("instructions").get("readOnly").asBoolean()).isTrue();

        JsonNode ping = body(handler.handle(fixture.member, "{\"jsonrpc\":\"2.0\",\"id\":\"p\",\"method\":\"ping\"}"));
        assertThat(ping.get("id").asText()).isEqualTo("p");
        assertThat(ping.get("result").isObject()).isTrue();
        assertThat(ping.get("result").isEmpty()).isTrue();

        JsonNode list = body(handler.handle(fixture.member, "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}"));
        JsonNode tools = list.get("result").get("tools");
        assertThat(tools).hasSize(5);
        assertThat(tools.findValuesAsText("name")).containsExactly(
                "get_requirement_baseline", "get_prd_template", "get_prd_sections",
                "get_finding_status", "search_approved_knowledge");
        for (JsonNode tool : tools) {
            assertThat(tool.get("description").asText()).isNotBlank();
            assertThat(tool.get("inputSchema").get("type").asText()).isEqualTo("object");
        }
    }

    @Test
    void toolsCallExecutesWhitelistedToolAndReturnsJsonText() throws Exception {
        McpJsonRpcHandler.JsonRpcHttpResponse response = handler.handle(fixture.member, """
                {"jsonrpc":"2.0","id":3,"method":"tools/call","params":{
                  "name":"get_prd_template","arguments":{"templateVersion":"TPL-v1.0"}}}
                """);

        assertThat(response.status()).isEqualTo(200);
        JsonNode body = MAPPER.readTree(response.body());
        assertThat(body.get("id").asInt()).isEqualTo(3);
        JsonNode result = body.get("result");
        assertThat(result.get("isError").asBoolean()).isFalse();
        assertThat(result.get("content")).hasSize(1);
        assertThat(result.get("content").get(0).get("type").asText()).isEqualTo("text");
        JsonNode payload = MAPPER.readTree(result.get("content").get(0).get("text").asText());
        assertThat(payload.get("templateId").asText()).isEqualTo("prd-standard");
        assertThat(payload.get("version").asText()).isEqualTo("TPL-v1.0");
        assertThat(fixture.audits.last().outcome()).isEqualTo("SUCCEEDED");
    }

    @Test
    void forbiddenToolsAndFailedExecutionsReturnToolErrorResults() throws Exception {
        JsonNode forbidden = body(handler.handle(fixture.member, """
                {"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"freeze_baseline","arguments":{}}}
                """));
        JsonNode forbiddenResult = forbidden.get("result");
        assertThat(forbiddenResult.get("isError").asBoolean()).isTrue();
        assertThat(forbiddenResult.get("content").get(0).get("text").asText())
                .contains("[TOOL_NOT_ALLOWED]").contains("freeze_baseline");
        assertThat(fixture.audits.last().outcome()).isEqualTo("NOT_ALLOWED");

        JsonNode unknown = body(handler.handle(fixture.member, """
                {"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"no_such_tool"}}
                """));
        assertThat(unknown.get("result").get("isError").asBoolean()).isTrue();
        assertThat(unknown.get("result").get("content").get(0).get("text").asText()).contains("TOOL_NOT_ALLOWED");

        JsonNode invalidArgs = body(handler.handle(fixture.member, """
                {"jsonrpc":"2.0","id":6,"method":"tools/call","params":{"name":"get_prd_template","arguments":{}}}
                """));
        assertThat(invalidArgs.get("result").get("isError").asBoolean()).isTrue();
        assertThat(invalidArgs.get("result").get("content").get(0).get("text").asText()).contains("INVALID_ARGUMENTS");

        JsonNode denied = body(handler.handle(fixture.outsider, """
                {"jsonrpc":"2.0","id":7,"method":"tools/call","params":{"name":"get_prd_template","arguments":{"templateVersion":"TPL-v1.0"}}}
                """));
        assertThat(denied.get("result").get("isError").asBoolean()).isTrue();
        assertThat(denied.get("result").get("content").get(0).get("text").asText()).contains("PERMISSION_DENIED");
    }

    @Test
    void jsonRpcProtocolErrorsAreReturnedWithStandardCodes() throws Exception {
        JsonNode parseError = body(handler.handle(fixture.member, "{not-json"));
        assertThat(parseError.get("error").get("code").asInt()).isEqualTo(-32700);
        assertThat(parseError.get("id").isNull()).isTrue();

        assertThat(body(handler.handle(fixture.member, "[]")).get("error").get("code").asInt()).isEqualTo(-32600);
        assertThat(body(handler.handle(fixture.member, "{\"jsonrpc\":\"1.0\",\"id\":1,\"method\":\"ping\"}"))
                .get("error").get("code").asInt()).isEqualTo(-32600);
        assertThat(body(handler.handle(fixture.member, "{\"jsonrpc\":\"2.0\",\"id\":1}"))
                .get("error").get("code").asInt()).isEqualTo(-32600);

        JsonNode methodNotFound = body(handler.handle(
                fixture.member, "{\"jsonrpc\":\"2.0\",\"id\":\"abc\",\"method\":\"prompts/list\"}"));
        assertThat(methodNotFound.get("id").asText()).isEqualTo("abc");
        assertThat(methodNotFound.get("error").get("code").asInt()).isEqualTo(-32601);
        assertThat(methodNotFound.get("error").get("message").asText()).contains("prompts/list");

        assertThat(body(handler.handle(fixture.member,
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\"}")).get("error").get("code").asInt())
                .isEqualTo(-32602);
        assertThat(body(handler.handle(fixture.member,
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{}}"))
                .get("error").get("code").asInt()).isEqualTo(-32602);
        assertThat(body(handler.handle(fixture.member,
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"get_prd_template\",\"arguments\":\"bad\"}}"))
                .get("error").get("code").asInt()).isEqualTo(-32602);
    }

    @Test
    void notificationsReturnAcceptedWithoutBody() {
        McpJsonRpcHandler.JsonRpcHttpResponse notification = handler.handle(
                fixture.member, "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}");

        assertThat(notification.status()).isEqualTo(202);
        assertThat(notification.body()).isEmpty();
        assertThat(fixture.audits.audits()).isEmpty();
    }

    private static JsonNode body(McpJsonRpcHandler.JsonRpcHttpResponse response) throws Exception {
        return MAPPER.readTree(response.body());
    }
}
