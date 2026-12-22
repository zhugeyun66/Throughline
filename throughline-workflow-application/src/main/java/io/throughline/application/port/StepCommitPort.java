package io.throughline.application.port;

import io.throughline.workflow.WorkflowEvent;
import io.throughline.workflow.WorkflowPolicy;
import java.util.List;

/**
 * 步骤提交端口：把一次 Agent 步骤的结果原子落库（技术方案 §12）。
 *
 * <p>实现必须保证：状态迁移、领域事件、待执行任务与产物/聚合写入在同一事务内提交；
 * 命令被拒绝、门禁不通过或写入失败时整体回滚；幂等重放不重复写入。
 */
public interface StepCommitPort {

    /** 创建工作流并提交原始需求与首个任务。 */
    List<WorkflowEvent> start(WorkflowStart start);

    /** 提交一次步骤结果。 */
    List<WorkflowEvent> commit(StepCommit commit, WorkflowPolicy policy);
}
