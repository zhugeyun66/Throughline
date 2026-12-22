package io.throughline.persistence.workflow;

import io.throughline.application.port.WorkflowEventStream;
import io.throughline.workflow.WorkflowEvent;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * 工作流事件只读端口的持久化实现。
 */
@Component
public class WorkflowEventStreamAdapter implements WorkflowEventStream {

    private final WorkflowEventStore eventStore;

    public WorkflowEventStreamAdapter(WorkflowEventStore eventStore) {
        this.eventStore = eventStore;
    }

    @Override
    public List<WorkflowEvent> findAfter(UUID workflowId, long afterSequence) {
        return eventStore.findAfter(workflowId, afterSequence);
    }

    @Override
    public long latestSequence(UUID workflowId) {
        return eventStore.latestSequence(workflowId);
    }
}
