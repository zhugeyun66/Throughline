package io.throughline.persistence.workflow;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 工作流实例的 Spring Data JPA 仓库。
 */
public interface WorkflowInstanceJpaRepository extends JpaRepository<WorkflowInstanceEntity, UUID> {

    /** 提交命令时加行锁，保证并发命令串行化。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from WorkflowInstanceEntity w where w.id = :id")
    Optional<WorkflowInstanceEntity> findByIdForUpdate(@Param("id") UUID id);

    List<WorkflowInstanceEntity> findByProjectIdOrderByCreatedAtAsc(String projectId);
}