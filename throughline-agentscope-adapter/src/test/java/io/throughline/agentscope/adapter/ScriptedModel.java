package io.throughline.agentscope.adapter;

import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.ChatUsage;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.core.model.ToolSchema;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import reactor.core.publisher.Flux;

/**
 * 脚本化假模型：不调用任何真实模型，只返回固定文本（开发计划 M6：不做真实模型调用）。
 *
 * <p>用于验证 AgentScope 2.0.5 运行期在平台依赖基线（Boot 4.2.1 / reactor 2026.0.1 / Jackson 2.21.9）
 * 上可正常完成一次带状态持久化的运行。
 */
final class ScriptedModel implements Model {

    private final String reply;
    private final AtomicInteger calls = new AtomicInteger();

    ScriptedModel(String reply) {
        this.reply = reply;
    }

    int calls() {
        return calls.get();
    }

    @Override
    public Flux<ChatResponse> stream(List<Msg> messages, List<ToolSchema> tools, GenerateOptions options) {
        calls.incrementAndGet();
        List<ContentBlock> content = List.of(TextBlock.builder().text(reply).build());
        ChatResponse response = new ChatResponse(
                "response-" + calls.get(), content, new ChatUsage(10, 20, 0.1), Map.of(), "stop");
        return Flux.just(response);
    }

    @Override
    public String getModelName() {
        return "scripted-model";
    }
}
