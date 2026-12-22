package io.throughline.application.context;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 一次澄清问答：分析师提出的问题与用户的回答（技术方案 §7.1）。
 *
 * <p>“暂不确定”不能只存在于聊天中：未回答的问题会一直保留在需求清单里，并标明是否阻塞冻结。
 *
 * @param exchangeId      问答编号
 * @param questionId      问题编号
 * @param question        问题
 * @param reason          提问原因
 * @param options         可选项
 * @param impact          不回答的影响
 * @param recommendation  推荐项
 * @param allowsUndecided 是否支持“暂不确定”
 * @param answer          用户回答，未回答时为空
 * @param answeredBy      回答人
 * @param askedAt         提问时间
 * @param answeredAt      回答时间
 */
public record ClarificationExchange(
        String exchangeId,
        String questionId,
        String question,
        String reason,
        List<String> options,
        String impact,
        String recommendation,
        boolean allowsUndecided,
        String answer,
        String answeredBy,
        Instant askedAt,
        Instant answeredAt) {

    public ClarificationExchange {
        requireText(exchangeId, "exchangeId");
        requireText(questionId, "questionId");
        requireText(question, "question");
        options = options == null ? List.of() : List.copyOf(options);
        Objects.requireNonNull(askedAt, "askedAt");
    }

    /** 是否已回答。 */
    public boolean isAnswered() {
        return answer != null && !answer.isBlank();
    }

    /** 记录用户回答。 */
    public ClarificationExchange answer(String answerText, String by, Instant now) {
        requireText(answerText, "answer");
        requireText(by, "by");
        Objects.requireNonNull(now, "now");
        return new ClarificationExchange(
                exchangeId, questionId, question, reason, options, impact, recommendation,
                allowsUndecided, answerText, by, askedAt, now);
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
