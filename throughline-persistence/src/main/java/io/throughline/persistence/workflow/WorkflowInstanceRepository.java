package io.throughline.persistence.workflow;

import io.throughline.workflow.WorkflowInstance;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作流实例的领域仓库。
 */
@Repository
public class WorkflowInstanceRepository {

    private final WorkflowInstanceJpaRepository jpaRepository;
    private final WorkflowInstanceMapper mapper;

    public WorkflowInstanceRepository(WorkflowInstanceJpaRepository jpaRepository, WorkflowInstanceMapper mapper) {
        this.jpaRepository = jpaRepository;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public Optional<WorkflowInstance> findById(UUID id) {
        return jpaRepository.findById(id).map(mapper::toDomain);
    }

    @Transactional(readOnly = true)
    public List<WorkflowInstance> findByProjectId(String projectId) {
        return jpaRepository.findByProjectIdOrderByCreatedAtAsc(projectId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    /** 插入新工作流实例。 */
    @Transactional
    public void insert(WorkflowInstance instance, Instant now) {
        jpaRepository.save(mapper.toNewEntity(instance, now));
    }
}