package io.throughline.springai.observation;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * Micrometer 实现的 AI 观测：耗时、Token、费用、检索命中与工具结果统一进入指标系统。
 */
public final class MicrometerAiObservationRecorder implements AiObservationRecorder {

    private final MeterRegistry registry;

    public MicrometerAiObservationRecorder(MeterRegistry registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    @Override
    public void recordModelCall(ModelCallMetric metric) {
        Objects.requireNonNull(metric, "metric");
        String model = safe(metric.model());
        String outcome = metric.success() ? "success" : "error";
        Counter.builder("throughline.ai.model.calls")
                .tag("model", model)
                .tag("outcome", outcome)
                .register(registry)
                .increment();
        Timer.builder("throughline.ai.model.latency")
                .tag("model", model)
                .tag("outcome", outcome)
                .register(registry)
                .record(Duration.ofNanos(Math.max(0, metric.latencyNanos())));
        if (metric.promptTokens() > 0) {
            Counter.builder("throughline.ai.model.tokens")
                    .tag("model", model)
                    .tag("type", "prompt")
                    .register(registry)
                    .increment(metric.promptTokens());
        }
        if (metric.completionTokens() > 0) {
            Counter.builder("throughline.ai.model.tokens")
                    .tag("model", model)
                    .tag("type", "completion")
                    .register(registry)
                    .increment(metric.completionTokens());
        }
        BigDecimal cost = metric.estimatedCost() == null ? BigDecimal.ZERO : metric.estimatedCost();
        if (cost.signum() > 0) {
            Counter.builder("throughline.ai.model.cost")
                    .tag("model", model)
                    .register(registry)
                    .increment(cost.doubleValue());
        }
        if (!metric.success() && metric.errorType() != null && !metric.errorType().isBlank()) {
            Counter.builder("throughline.ai.model.errors")
                    .tag("model", model)
                    .tag("error", metric.errorType())
                    .register(registry)
                    .increment();
        }
        if (metric.referenceCount() > 0) {
            Counter.builder("throughline.ai.model.references")
                    .tag("model", model)
                    .register(registry)
                    .increment(metric.referenceCount());
        }
    }

    @Override
    public void recordModelValidation(
            String contractId, String contractVersion, boolean passed, List<String> violationCodes) {
        String contract = safe(contractId) + ":" + safe(contractVersion);
        Counter.builder("throughline.ai.model.validation")
                .tag("contract", contract)
                .tag("outcome", passed ? "passed" : "rejected")
                .register(registry)
                .increment();
        if (!passed && violationCodes != null) {
            for (String code : violationCodes) {
                Counter.builder("throughline.ai.model.validation.violations")
                        .tag("contract", contract)
                        .tag("code", safe(code))
                        .register(registry)
                        .increment();
            }
        }
    }

    @Override
    public void recordKnowledgeSearch(KnowledgeSearchMetric metric) {
        Objects.requireNonNull(metric, "metric");
        String outcome = !metric.success() ? "error" : metric.hits() > 0 ? "hit" : "miss";
        Counter.builder("throughline.ai.knowledge.search")
                .tag("outcome", outcome)
                .register(registry)
                .increment();
        Timer.builder("throughline.ai.knowledge.latency")
                .tag("outcome", outcome)
                .register(registry)
                .record(Duration.ofNanos(Math.max(0, metric.latencyNanos())));
    }

    @Override
    public void recordToolCall(ToolCallMetric metric) {
        Objects.requireNonNull(metric, "metric");
        Counter.builder("throughline.ai.tool.calls")
                .tag("tool", safe(metric.toolName()))
                .tag("outcome", safe(metric.outcome()))
                .register(registry)
                .increment();
        Timer.builder("throughline.ai.tool.latency")
                .tag("tool", safe(metric.toolName()))
                .register(registry)
                .record(Duration.ofNanos(Math.max(0, metric.latencyNanos())));
    }

    private static String safe(String value) {
        return value == null || value.isBlank() ? "unknown" : value;
    }
}
