package io.throughline.application.port;

import io.throughline.workflow.WorkflowEvent;
import java.util.List;

/**
 * 已提交事件推送端口：事务提交后推送事件序号，供 SSE 广播（技术方案 §12、§14.2）。
 *
 * <p>事件可能重复投递，消费方按事件序号去重；推送失败不影响已提交的业务事务。
 */
@FunctionalInterface
public interface CommittedEventPublisher {

    void publish(List<WorkflowEvent> committedEvents);
}
