package io.throughline.application.port;

import io.throughline.workflow.WorkflowEvent;
import java.util.List;
import java.util.UUID;

/**
 * 工作流事件只读端口：页面断线后按事件序号补取（技术方案 §14.2）。
 */
public interface WorkflowEventStream {

    /** 指定序号之后的事件，按序号升序。 */
    List<WorkflowEvent> findAfter(UUID workflowId, long afterSequence);

    /** 当前最大事件序号。 */
    long latestSequence(UUID workflowId);
}
