package io.throughline.springai.observation;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class MicrometerAiObservationRecorderTest {

    @Test
    void recordsModelTokensCostLatencyReferencesAndErrors() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        MicrometerAiObservationRecorder recorder = new MicrometerAiObservationRecorder(registry);

        recorder.recordModelCall(new AiObservationRecorder.ModelCallMetric(
                "gpt-x", 100, 50, new BigDecimal("0.015"), 2_000_000L, true, 2, null));
        recorder.recordModelCall(new AiObservationRecorder.ModelCallMetric(
                " ", 0, 0, null, -5L, false, 0, "TimeoutException"));

        assertThat(registry.get("throughline.ai.model.calls").tag("model", "gpt-x").tag("outcome", "success")
                .counter().count()).isEqualTo(1.0);
        assertThat(registry.get("throughline.ai.model.tokens").tag("model", "gpt-x").tag("type", "prompt")
                .counter().count()).isEqualTo(100.0);
        assertThat(registry.get("throughline.ai.model.tokens").tag("model", "gpt-x").tag("type", "completion")
                .counter().count()).isEqualTo(50.0);
        assertThat(registry.get("throughline.ai.model.cost").tag("model", "gpt-x").counter().count())
                .isEqualTo(0.015);
        assertThat(registry.get("throughline.ai.model.references").tag("model", "gpt-x").counter().count())
                .isEqualTo(2.0);
        assertThat(registry.get("throughline.ai.model.latency").tag("model", "gpt-x").timer().count())
                .isEqualTo(1L);
        assertThat(registry.get("throughline.ai.model.calls").tag("model", "unknown").tag("outcome", "error")
                .counter().count()).isEqualTo(1.0);
        assertThat(registry.get("throughline.ai.model.errors").tag("model", "unknown").tag("error", "TimeoutException")
                .counter().count()).isEqualTo(1.0);
        Timer errorTimer = registry.get("throughline.ai.model.latency")
                .tag("model", "unknown").tag("outcome", "error").timer();
        assertThat(errorTimer.count()).isEqualTo(1L);
        assertThat(registry.find("throughline.ai.model.cost").tag("model", "unknown").counter()).isNull();
        assertThat(registry.find("throughline.ai.model.tokens").tag("model", "unknown").counter()).isNull();
        assertThat(registry.find("throughline.ai.model.references").tag("model", "unknown").counter()).isNull();
    }

    @Test
    void recordsValidationOutcomesAndViolationCodes() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        MicrometerAiObservationRecorder recorder = new MicrometerAiObservationRecorder(registry);

        recorder.recordModelValidation("prd-review", "1.0.0", true, List.of("IGNORED"));
        recorder.recordModelValidation("prd-review", "1.0.0", false, List.of("REQUIRED_FIELD_MISSING", "REQUIRED_FIELD_MISSING"));
        recorder.recordModelValidation(null, null, true, null);

        assertThat(registry.get("throughline.ai.model.validation")
                .tag("contract", "prd-review:1.0.0").tag("outcome", "passed").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("throughline.ai.model.validation")
                .tag("contract", "prd-review:1.0.0").tag("outcome", "rejected").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("throughline.ai.model.validation")
                .tag("contract", "unknown:unknown").tag("outcome", "passed").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("throughline.ai.model.validation.violations")
                .tag("contract", "prd-review:1.0.0").tag("code", "REQUIRED_FIELD_MISSING").counter().count())
                .isEqualTo(2.0);
    }

    @Test
    void recordsKnowledgeSearchAndToolCalls() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        MicrometerAiObservationRecorder recorder = new MicrometerAiObservationRecorder(registry);

        recorder.recordKnowledgeSearch(new AiObservationRecorder.KnowledgeSearchMetric(1_000_000L, 2, true));
        recorder.recordKnowledgeSearch(new AiObservationRecorder.KnowledgeSearchMetric(1_000_000L, 0, true));
        recorder.recordKnowledgeSearch(new AiObservationRecorder.KnowledgeSearchMetric(-1L, 0, false));
        recorder.recordToolCall(new AiObservationRecorder.ToolCallMetric("get_prd_template", "SUCCEEDED", 500_000L));
        recorder.recordToolCall(new AiObservationRecorder.ToolCallMetric(null, null, 0L));

        assertThat(registry.get("throughline.ai.knowledge.search").tag("outcome", "hit").counter().count())
                .isEqualTo(1.0);
        assertThat(registry.get("throughline.ai.knowledge.search").tag("outcome", "miss").counter().count())
                .isEqualTo(1.0);
        assertThat(registry.get("throughline.ai.knowledge.search").tag("outcome", "error").counter().count())
                .isEqualTo(1.0);
        assertThat(registry.get("throughline.ai.knowledge.latency").tag("outcome", "hit").timer().count())
                .isEqualTo(1L);
        assertThat(registry.get("throughline.ai.tool.calls")
                .tag("tool", "get_prd_template").tag("outcome", "SUCCEEDED").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("throughline.ai.tool.calls")
                .tag("tool", "unknown").tag("outcome", "unknown").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("throughline.ai.tool.latency").tag("tool", "get_prd_template").timer().count())
                .isEqualTo(1L);
    }
}
