package io.throughline.application.task;

/**
 * 后台任务类型：决定由哪个步骤处理器消费（技术方案 §12）。
 */
public enum AgentTaskType {

    /** 需求分析。 */
    REQUIREMENT_ANALYSIS,

    /** 产品需求专家咨询。 */
    EXPERT_CONSULTATION,

    /** PRD 编写（含结构返工）。 */
    PRD_DRAFTING,

    /** 模板结构检查：确定性 Java 服务，不建模成 Agent（技术方案 §9.1）。 */
    STRUCTURE_VALIDATION,

    /** PRD 独立评审与复查。 */
    PRD_REVIEW,

    /** PRD 修订。 */
    PRD_REVISION;

    /** Outbox 事件类型。 */
    public String eventType() {
        return "AGENT_TASK_" + name();
    }

    /** 从 Outbox 事件类型解析任务类型；不匹配时返回空。 */
    public static java.util.Optional<AgentTaskType> fromEventType(String eventType) {
        for (AgentTaskType type : values()) {
            if (type.eventType().equals(eventType)) {
                return java.util.Optional.of(type);
            }
        }
        return java.util.Optional.empty();
    }
}
