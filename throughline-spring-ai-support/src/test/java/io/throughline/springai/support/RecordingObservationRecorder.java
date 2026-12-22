package io.throughline.springai.support;

import io.throughline.springai.observation.AiObservationRecorder;
import java.util.ArrayList;
import java.util.List;

/** 记录式观测实现：断言服务层与 Advisor 上报的指标内容。 */
public final class RecordingObservationRecorder implements AiObservationRecorder {

    public final List<ModelCallMetric> modelCalls = new ArrayList<>();
    public final List<String> validations = new ArrayList<>();
    public final List<KnowledgeSearchMetric> knowledgeSearches = new ArrayList<>();
    public final List<ToolCallMetric> toolCalls = new ArrayList<>();

    @Override
    public void recordModelCall(ModelCallMetric metric) {
        modelCalls.add(metric);
    }

    @Override
    public void recordModelValidation(
            String contractId, String contractVersion, boolean passed, List<String> violationCodes) {
        validations.add(contractId + ":" + contractVersion + ":" + passed + ":" + String.join(",", violationCodes));
    }

    @Override
    public void recordKnowledgeSearch(KnowledgeSearchMetric metric) {
        knowledgeSearches.add(metric);
    }

    @Override
    public void recordToolCall(ToolCallMetric metric) {
        toolCalls.add(metric);
    }
}
