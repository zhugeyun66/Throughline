package io.throughline.app;

import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

/** 可脚本化假 ChatModel：用于应用装配下的直连模型 / Advisor 验证。 */
final class ScriptedChatModel implements ChatModel {

    private final List<Prompt> prompts = new ArrayList<>();
    private String responseText = "{}";
    private RuntimeException failure;

    void respondWith(String text) {
        responseText = text;
        failure = null;
    }

    void failWith(RuntimeException failure) {
        this.failure = failure;
    }

    List<Prompt> prompts() {
        return List.copyOf(prompts);
    }

    Prompt lastPrompt() {
        return prompts.get(prompts.size() - 1);
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        prompts.add(prompt);
        if (failure != null) {
            throw failure;
        }
        return new ChatResponse(
                List.of(new Generation(new AssistantMessage(responseText))),
                ChatResponseMetadata.builder()
                        .id("it-response-1")
                        .model("test-model")
                        .usage(new DefaultUsage(12, 8, 20))
                        .build());
    }
}
