package io.throughline.app;

import io.throughline.application.fake.ClosedLoopScript;
import io.throughline.application.support.Json;
import io.throughline.artifact.AgentRun;
import io.throughline.artifact.TemplateVersion;
import io.throughline.external.ExternalAgentException;
import io.throughline.external.ExternalAgentRequest;
import io.throughline.external.ExternalAgentResponse;
import io.throughline.external.ExternalAgentTransport;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 脚本化外部 Agent 传输：按角色返回契约载荷，可注入失败，用于连接器端到端测试。
 */
final class ScriptedExternalTransport implements ExternalAgentTransport {

    private final Map<AgentRun.Role, List<String>> payloads = new EnumMap<>(AgentRun.Role.class);
    private final Map<AgentRun.Role, AtomicInteger> cursors = new EnumMap<>(AgentRun.Role.class);
    private final Map<AgentRun.Role, AtomicInteger> failuresRemaining = new EnumMap<>(AgentRun.Role.class);
    private final Map<AgentRun.Role, ExternalAgentException.Kind> failureKinds = new EnumMap<>(AgentRun.Role.class);

    ScriptedExternalTransport(TemplateVersion template) {
        payloads.put(AgentRun.Role.REQUIREMENT_ANALYST, List.of(
                Json.toJson(ClosedLoopScript.analysisWithQuestion()),
                Json.toJson(ClosedLoopScript.analysisReady())));
        payloads.put(AgentRun.Role.PRODUCT_EXPERT, List.of(Json.toJson(ClosedLoopScript.consultation())));
        payloads.put(AgentRun.Role.PRD_AUTHOR, List.of(
                Json.toJson(ClosedLoopScript.draft(template, "首次编写")),
                Json.toJson(ClosedLoopScript.draft(template, "按评审意见修订"))));
        payloads.put(AgentRun.Role.PRD_REVIEWER, List.of(
                Json.toJson(ClosedLoopScript.reviewWithDefect()),
                Json.toJson(ClosedLoopScript.reviewResolved())));
        payloads.put(AgentRun.Role.PRODUCT_DESIGN_ADVISOR, List.of());
    }

    /** 让指定角色的前 count 次调用失败。 */
    void failTimes(AgentRun.Role role, int count, ExternalAgentException.Kind kind) {
        failuresRemaining.put(role, new AtomicInteger(count));
        failureKinds.put(role, kind);
    }

    @Override
    public ExternalAgentResponse call(ExternalAgentRequest request) {
        AtomicInteger remaining = failuresRemaining.get(request.role());
        if (remaining != null && remaining.getAndDecrement() > 0) {
            throw new ExternalAgentException(failureKinds.get(request.role()), "注入的外部失败");
        }
        List<String> candidates = payloads.get(request.role());
        if (candidates == null || candidates.isEmpty()) {
            throw new ExternalAgentException(ExternalAgentException.Kind.UNRECOVERABLE, "没有为角色准备载荷");
        }
        int index = cursors.computeIfAbsent(request.role(), role -> new AtomicInteger()).getAndIncrement();
        return ExternalAgentResponse.of(candidates.get(Math.min(index, candidates.size() - 1)));
    }
}
