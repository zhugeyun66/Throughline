package io.throughline.springai.support;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

/** 可脚本化假 ChatModel：记录 Prompt（用于断言 Advisor 注入）并返回固定模型元数据。 */
public final class StubChatModel implements ChatModel {

    private final List<Prompt> prompts = new ArrayList<>();
    private Function<Prompt, String> responder = prompt -> "{}";
    private RuntimeException failure;

    public void respondWith(String text) {
        this.failure = null;
        this.responder = prompt -> text;
    }

    public void failWith(RuntimeException failure) {
        this.failure = failure;
    }

    public List<Prompt> prompts() {
        return List.copyOf(prompts);
    }

    public List<Message> lastMessages() {
        return prompts.get(prompts.size() - 1).getInstructions();
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        prompts.add(prompt);
        if (failure != null) {
            throw failure;
        }
        String text = responder.apply(prompt);
        return new ChatResponse(
                List.of(new Generation(new AssistantMessage(text))),
                ChatResponseMetadata.builder()
                        .id("resp-1")
                        .model("stub-model")
                        .usage(new DefaultUsage(12, 8, 20))
                        .build());
    }
}
