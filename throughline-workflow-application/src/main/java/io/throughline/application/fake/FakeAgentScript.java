package io.throughline.application.fake;

import com.fasterxml.jackson.databind.JsonNode;
import io.throughline.application.support.Json;
import io.throughline.artifact.AgentRun;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 可回放的假 Agent 脚本：按 {@code 角色 + 步骤键} 提供确定性响应序列。
 *
 * <p>同一脚本重复执行得到相同结果；某个键的响应用尽后重复最后一条，
 * 因此既能覆盖“第一次不合格、第二次合格”的重试场景，也能覆盖重复投递。
 */
public final class FakeAgentScript {

    private final Map<String, List<ScriptedReply>> replies;
    private final Map<String, Integer> cursors = new ConcurrentHashMap<>();

    private FakeAgentScript(Map<String, List<ScriptedReply>> replies) {
        this.replies = replies;
    }

    /**
     * 脚本条目。
     *
     * @param role    Agent 角色
     * @param stepKey 步骤键
     * @param replies 响应序列
     */
    public record Entry(AgentRun.Role role, String stepKey, List<ScriptedReply> replies) {

        public Entry {
            Objects.requireNonNull(role, "role");
            Objects.requireNonNull(stepKey, "stepKey");
            replies = List.copyOf(replies);
        }
    }

    public static FakeAgentScript of(List<Entry> entries) {
        Map<String, List<ScriptedReply>> map = new LinkedHashMap<>();
        for (Entry entry : entries) {
            map.put(key(entry.role(), entry.stepKey()), entry.replies());
        }
        return new FakeAgentScript(Map.copyOf(map));
    }

    /**
     * 从 JSON 装载脚本。
     *
     * <p>格式：{@code {"steps":[{"role":"PRD_AUTHOR","stepKey":"prd-drafting","replies":[{"kind":"JSON","payload":{...}}]}]}}。
     * {@code payload} 为对象时按紧凑 JSON 序列化，为字符串时原样使用。
     */
    public static FakeAgentScript fromJson(String json) {
        try {
            JsonNode root = Json.mapper().readTree(json);
            List<Entry> entries = new ArrayList<>();
            for (JsonNode step : root.get("steps")) {
                List<ScriptedReply> replies = new ArrayList<>();
                for (JsonNode reply : step.get("replies")) {
                    replies.add(new ScriptedReply(
                            ScriptedReply.Kind.valueOf(reply.get("kind").asText()),
                            payloadOf(reply.get("payload")),
                            reply.has("message") ? reply.get("message").asText() : null));
                }
                entries.add(new Entry(
                        AgentRun.Role.valueOf(step.get("role").asText()),
                        step.get("stepKey").asText(),
                        replies));
            }
            return of(entries);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("假 Agent 脚本解析失败：" + e.getMessage(), e);
        } catch (Exception e) {
            throw new IllegalArgumentException("假 Agent 脚本解析失败：" + e.getMessage(), e);
        }
    }

    /** 从类路径资源装载脚本。 */
    public static FakeAgentScript fromResource(String resourcePath) {
        try (InputStream stream = Thread.currentThread().getContextClassLoader().getResourceAsStream(resourcePath)) {
            if (stream == null) {
                throw new IllegalArgumentException("找不到脚本资源：" + resourcePath);
            }
            return fromJson(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("读取脚本资源失败：" + resourcePath, e);
        }
    }

    /** 取下一个响应；用尽后重复最后一条。 */
    public ScriptedReply next(AgentRun.Role role, String stepKey) {
        String key = key(role, stepKey);
        List<ScriptedReply> list = replies.get(key);
        if (list == null || list.isEmpty()) {
            throw new IllegalStateException("脚本没有为 " + key + " 准备响应");
        }
        int index = cursors.merge(key, 1, Integer::sum) - 1;
        return list.get(Math.min(index, list.size() - 1));
    }

    private static String payloadOf(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        return node.isTextual() ? node.asText() : node.toString();
    }

    private static String key(AgentRun.Role role, String stepKey) {
        return role.name() + "|" + stepKey;
    }
}
