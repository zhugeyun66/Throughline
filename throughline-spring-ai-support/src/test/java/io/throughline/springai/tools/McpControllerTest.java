package io.throughline.springai.tools;

import static org.assertj.core.api.Assertions.assertThat;

import io.throughline.springai.support.ToolTestFixture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

class McpControllerTest {

    private ToolTestFixture fixture;
    private McpController controller;

    @BeforeEach
    void setUp() {
        fixture = new ToolTestFixture(100);
        controller = new McpController(new McpJsonRpcHandler(fixture.gateway, fixture.catalog));
    }

    @Test
    void requiresActorRoleAndProjectHeaders() {
        MockHttpServletRequest missingActor = new MockHttpServletRequest();
        ResponseEntity<String> response = controller.handle("{}", missingActor);
        assertThat(response.getStatusCode().value()).isEqualTo(401);
        assertThat(response.getBody()).contains("UNAUTHORIZED");

        MockHttpServletRequest invalidRole = request("member-1", "ADMIN", "project-1");
        assertThat(controller.handle("{}", invalidRole).getStatusCode().value()).isEqualTo(401);

        MockHttpServletRequest systemRole = request("member-1", "SYSTEM", "project-1");
        assertThat(controller.handle("{}", systemRole).getStatusCode().value()).isEqualTo(401);

        MockHttpServletRequest missingProject = request("member-1", "PROJECT_MEMBER", null);
        ResponseEntity<String> noProject = controller.handle("{}", missingProject);
        assertThat(noProject.getStatusCode().value()).isEqualTo(400);
        assertThat(noProject.getBody()).contains("INVALID_REQUEST");
    }

    @Test
    void forwardsValidRequestsAndPreservesNotificationStatus() {
        MockHttpServletRequest request = request("member-1", "PROJECT_MEMBER", "project-1");
        request.addHeader("X-Request-Id", "trace-1");
        ResponseEntity<String> ping = controller.handle("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}", request);

        assertThat(ping.getStatusCode().value()).isEqualTo(200);
        assertThat(ping.getHeaders().getContentType().toString()).startsWith("application/json");
        assertThat(ping.getBody()).contains("\"result\"");

        ResponseEntity<String> notification = controller.handle(
                "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}",
                request("member-1", "PROJECT_MEMBER", "project-1"));
        assertThat(notification.getStatusCode().value()).isEqualTo(202);
        assertThat(notification.getBody()).isNull();
    }

    private static MockHttpServletRequest request(String actorId, String role, String projectId) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (actorId != null) {
            request.addHeader(McpController.ACTOR_ID_HEADER, actorId);
        }
        if (role != null) {
            request.addHeader(McpController.ACTOR_ROLE_HEADER, role);
        }
        if (projectId != null) {
            request.addHeader(McpController.PROJECT_HEADER, projectId);
        }
        return request;
    }
}
