package io.throughline.persistence.workflow;

import io.throughline.workflow.WorkflowEvent;
import java.util.List;

/**
 * 工作流事件发布器：事务提交后推送已提交的事件序号（技术方案 §12、§14.2）。
 *
 * <p>M4 提供空实现；SSE 推送在 M7 接入。
 */
@FunctionalInterface
public interface WorkflowEventPublisher {

    void publish(List<WorkflowEvent> committedEvents);
}