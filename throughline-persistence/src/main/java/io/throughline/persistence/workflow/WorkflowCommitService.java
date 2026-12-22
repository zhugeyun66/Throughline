package io.throughline.persistence.workflow;

import io.throughline.application.port.CommittedEventPublisher;
import io.throughline.persistence.artifact.ArtifactRepository;
import io.throughline.persistence.outbox.OutboxRepository;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.WorkflowCommand;
import io.throughline.workflow.WorkflowEvent;
import io.throughline.workflow.WorkflowInstance;
import io.throughline.workflow.WorkflowPolicy;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 事务内状态迁移 + Outbox（技术方案 §12）。
 *
 * <p>一个数据库事务内完成：校验版本、应用命令、更新工作流、写入领域事件、写入待执行任务，
 * 以及（Agent 结果提交时）保存正式产物版本。任何一步失败都整体回滚。
 */
@Service
public class WorkflowCommitService {

    private final WorkflowInstanceJpaRepository jpaRepository;
    private final WorkflowInstanceMapper mapper;
    private final WorkflowEventStore eventStore;
    private final OutboxRepository outboxRepository;
    private final ArtifactRepository artifactRepository;
    private final CommittedEventPublisher publisher;

    public WorkflowCommitService(
            WorkflowInstanceJpaRepository jpaRepository,
            WorkflowInstanceMapper mapper,
            WorkflowEventStore eventStore,
            OutboxRepository outboxRepository,
            ArtifactRepository artifactRepository,
            ObjectProvider<CommittedEventPublisher> publisher) {
        this.jpaRepository = jpaRepository;
        this.mapper = mapper;
        this.eventStore = eventStore;
        this.outboxRepository = outboxRepository;
        this.artifactRepository = artifactRepository;
        this.publisher = publisher.getIfAvailable(() -> committedEvents -> {
        });
    }

    /** 创建工作流实例并写入创建事件。 */
    @Transactional
    public List<WorkflowEvent> create(
            String projectId,
            String templateVersion,
            ActorRole actor,
            String idempotencyKey,
            Instant now,
            List<OutboxRequest> outboxRequests) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(templateVersion, "templateVersion");
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(idempotencyKey, "idempotencyKey");
        Objects.requireNonNull(now, "now");

        WorkflowInstance instance = WorkflowInstance.start(projectId, templateVersion, actor, idempotencyKey, now);
        jpaRepository.saveAndFlush(mapper.toNewEntity(instance, now));
        List<WorkflowEvent> events = instance.drainEvents();
        eventStore.appendAll(events);
        outboxRepository.appendAll(outboxRequests);
        publishAfterCommit(events);
        return events;
    }

    /**
     * 应用命令并提交状态迁移、事件、待执行任务与可选的产物修订。
     *
     * <p>幂等重放（相同幂等键）不会重复推进，也不会重复写入任务与产物。
     */
    @Transactional
    public List<WorkflowEvent> commit(
            UUID workflowId,
            WorkflowCommand command,
            WorkflowPolicy policy,
            List<OutboxRequest> outboxRequests,
            ArtifactWrite artifactWrite) {
        Objects.requireNonNull(workflowId, "workflowId");
        Objects.requireNonNull(command, "command");
        Objects.requireNonNull(policy, "policy");

        WorkflowInstanceEntity entity = jpaRepository.findByIdForUpdate(workflowId)
                .orElseThrow(() -> new IllegalArgumentException("工作流不存在：" + workflowId));
        WorkflowInstance instance = mapper.toDomain(entity);
        instance.apply(command, policy);
        List<WorkflowEvent> events = instance.drainEvents();
        if (events.isEmpty()) {
            return events;
        }

        mapper.applyTo(entity, instance, command.issuedAt());
        jpaRepository.save(entity);
        eventStore.appendAll(events);
        outboxRepository.appendAll(outboxRequests);
        if (artifactWrite != null) {
            artifactRepository.append(artifactWrite);
        }
        publishAfterCommit(events);
        return events;
    }

    private void publishAfterCommit(List<WorkflowEvent> events) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    publisher.publish(events);
                }
            });
        } else {
            publisher.publish(events);
        }
    }
}
