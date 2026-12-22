package io.throughline.external;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Objects;

/**
 * HTTP 传输：把最小必要输入包 POST 给外部 Agent 服务（技术方案 §11.1、§11.2）。
 *
 * <p>密钥只通过 {@link SecretSupplier} 在服务端注入认证头，不进入请求载荷；
 * 状态码映射为明确的失败类型，供韧性层决定是否重试。
 */
public final class HttpExternalAgentTransport implements ExternalAgentTransport {

    private final HttpClient client;
    private final URI endpoint;
    private final SecretSupplier secret;

    public HttpExternalAgentTransport(URI endpoint, SecretSupplier secret) {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(), endpoint, secret);
    }

    public HttpExternalAgentTransport(HttpClient client, URI endpoint, SecretSupplier secret) {
        this.client = Objects.requireNonNull(client, "client");
        this.endpoint = Objects.requireNonNull(endpoint, "endpoint");
        this.secret = Objects.requireNonNull(secret, "secret");
    }

    @Override
    public ExternalAgentResponse call(ExternalAgentRequest request) {
        HttpRequest httpRequest = HttpRequest.newBuilder(endpoint)
                .timeout(request.timeout())
                .header("Content-Type", "application/json")
                .header("X-Throughline-Idempotency-Key", request.idempotencyKey())
                .header("X-Throughline-Role", request.role().name())
                .header("X-Throughline-Task", request.taskId())
                .header("Authorization", secret.authorizationHeader())
                .POST(HttpRequest.BodyPublishers.ofString(body(request)))
                .build();
        try {
            HttpResponse<String> response = client.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return parse(response.body());
            }
            throw mapStatus(response.statusCode(), response.body());
        } catch (HttpTimeoutException e) {
            throw new ExternalAgentException(ExternalAgentException.Kind.TIMEOUT, "外部 Agent 调用超时", e);
        } catch (IOException e) {
            throw new ExternalAgentException(ExternalAgentException.Kind.TRANSPORT, "外部 Agent 传输失败：" + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ExternalAgentException(ExternalAgentException.Kind.CANCELLED, "外部 Agent 调用被取消", e);
        }
    }

    private static String body(ExternalAgentRequest request) {
        return ExternalAgentJson.toJson(java.util.Map.of(
                "connectorId", request.connectorId(),
                "role", request.role().name(),
                "taskId", request.taskId(),
                "idempotencyKey", request.idempotencyKey(),
                "runConfig", request.runConfig(),
                "input", ExternalAgentJson.readTree(request.inputPackage())));
    }

    private static ExternalAgentResponse parse(String body) {
        JsonNode node = ExternalAgentJson.readTree(body);
        JsonNode payload = node.get("payload");
        if (payload == null || payload.isNull()) {
            throw new ExternalAgentException(ExternalAgentException.Kind.UNRECOVERABLE, "外部响应缺少 payload");
        }
        String payloadText = payload.isTextual() ? payload.asText() : payload.toString();
        return new ExternalAgentResponse(
                payloadText,
                text(node, "externalSessionId"),
                node.path("inputTokens").asLong(0),
                node.path("outputTokens").asLong(0),
                node.hasNonNull("cost") ? new BigDecimal(node.get("cost").asText()) : null,
                Duration.ZERO);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static ExternalAgentException mapStatus(int status, String body) {
        String message = "外部 Agent 返回状态 " + status + "：" + truncate(body);
        if (status == 408 || status == 504) {
            return new ExternalAgentException(ExternalAgentException.Kind.TIMEOUT, message);
        }
        if (status == 429) {
            return new ExternalAgentException(ExternalAgentException.Kind.RATE_LIMITED, message);
        }
        if (status == 401 || status == 403) {
            return new ExternalAgentException(ExternalAgentException.Kind.AUTH, message);
        }
        if (status >= 500) {
            return new ExternalAgentException(ExternalAgentException.Kind.TRANSPORT, message);
        }
        return new ExternalAgentException(ExternalAgentException.Kind.UNRECOVERABLE, message);
    }

    private static String truncate(String body) {
        if (body == null) {
            return "";
        }
        return body.length() <= 200 ? body : body.substring(0, 200) + "…";
    }
}
