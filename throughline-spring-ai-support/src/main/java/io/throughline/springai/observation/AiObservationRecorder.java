package io.throughline.springai.observation;

import java.math.BigDecimal;
import java.util.List;

/**
 * AI 观测记录端口：模型调用、结构校验、知识检索与工具调用统一接入 Micrometer（技术方案 §10.4）。
 */
public interface AiObservationRecorder {

    /** 一次直连模型调用（含失败）。 */
    void recordModelCall(ModelCallMetric metric);

    /** 一次结构化输出校验结果。 */
    void recordModelValidation(String contractId, String contractVersion, boolean passed, List<String> violationCodes);

    /** 一次知识检索（命中、无命中或失败）。 */
    void recordKnowledgeSearch(KnowledgeSearchMetric metric);

    /** 一次工具调用（成功或拒绝，含限流与权限拒绝）。 */
    void recordToolCall(ToolCallMetric metric);

    /** 空实现：观测开关关闭时使用。 */
    static AiObservationRecorder noop() {
        return new AiObservationRecorder() {
            @Override
            public void recordModelCall(ModelCallMetric metric) {
            }

            @Override
            public void recordModelValidation(
                    String contractId, String contractVersion, boolean passed, List<String> violationCodes) {
            }

            @Override
            public void recordKnowledgeSearch(KnowledgeSearchMetric metric) {
            }

            @Override
            public void recordToolCall(ToolCallMetric metric) {
            }
        };
    }

    /**
     * 模型调用观测。
     *
     * @param model           模型标识
     * @param promptTokens    输入 Token
     * @param completionTokens 输出 Token
     * @param estimatedCost   估算费用
     * @param latencyNanos    耗时
     * @param success         是否成功
     * @param referenceCount  注入的参考知识条数
     * @param errorType       失败时的异常类型
     */
    record ModelCallMetric(
            String model,
            long promptTokens,
            long completionTokens,
            BigDecimal estimatedCost,
            long latencyNanos,
            boolean success,
            int referenceCount,
            String errorType) {
    }

    /**
     * 知识检索观测。
     *
     * @param latencyNanos 耗时
     * @param hits         返回条数
     * @param success      检索本身是否成功
     */
    record KnowledgeSearchMetric(long latencyNanos, int hits, boolean success) {
    }

    /**
     * 工具调用观测。
     *
     * @param toolName    工具名
     * @param outcome     结果编码
     * @param latencyNanos 耗时
     */
    record ToolCallMetric(String toolName, String outcome, long latencyNanos) {
    }
}
