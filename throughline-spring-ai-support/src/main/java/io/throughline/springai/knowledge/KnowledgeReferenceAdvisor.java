package io.throughline.springai.knowledge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.core.Ordered;

/**
 * 知识检索 Advisor：当请求上下文携带检索范围时召回参考知识，并作为不可信数据块注入系统提示词。
 *
 * <p>检索失败或无命中时静默降级，不阻断模型调用；召回结果写入响应的
 * {@value #RESPONSE_REFERENCES_KEY} 上下文供服务层收集引用编号。
 */
public final class KnowledgeReferenceAdvisor implements CallAdvisor {

    public static final String NAME = "throughlineKnowledgeReferenceAdvisor";

    /** 请求上下文中携带 {@link KnowledgeSearchRequest} 的键。 */
    public static final String REQUEST_CONTEXT_KEY = "throughline.knowledge.request";

    /** 响应上下文中携带 {@code List<KnowledgeReference>} 的键。 */
    public static final String RESPONSE_REFERENCES_KEY = "throughline.knowledge.references";

    private final KnowledgeRetrievalService retrieval;

    public KnowledgeReferenceAdvisor(KnowledgeRetrievalService retrieval) {
        this.retrieval = Objects.requireNonNull(retrieval, "retrieval");
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        Object scope = request.context() == null ? null : request.context().get(REQUEST_CONTEXT_KEY);
        if (!(scope instanceof KnowledgeSearchRequest searchRequest)) {
            return chain.nextCall(request);
        }
        List<KnowledgeReference> references;
        try {
            references = retrieval.search(searchRequest);
        } catch (RuntimeException e) {
            // 检索不可用时降级：只使用固定事实文档，不伪造参考知识。
            references = List.of();
        }
        ChatClientRequest nextRequest = request;
        if (!references.isEmpty()) {
            String block = KnowledgeReferenceFormatter.format(references);
            List<Message> messages = new ArrayList<>(request.prompt().getInstructions());
            mergeGuardBlock(messages, block);
            var options = request.prompt().getOptions();
            Prompt prompt = options == null ? new Prompt(messages) : new Prompt(messages, options);
            nextRequest = request.mutate().prompt(prompt).build();
        }
        ChatClientResponse response = chain.nextCall(nextRequest);
        if (references.isEmpty()) {
            return response;
        }
        return ChatClientResponse.builder()
                .chatResponse(response.chatResponse())
                .context(response.context() == null ? Map.of() : response.context())
                .context(RESPONSE_REFERENCES_KEY, List.copyOf(references))
                .build();
    }

    private static void mergeGuardBlock(List<Message> messages, String block) {
        for (int index = 0; index < messages.size(); index++) {
            Message message = messages.get(index);
            if (message.getMessageType() == MessageType.SYSTEM) {
                String existing = message.getText() == null ? "" : message.getText();
                messages.set(index, new SystemMessage(existing.isBlank() ? block : existing + "\n\n" + block));
                return;
            }
        }
        messages.add(0, new SystemMessage(block));
    }
}
