package io.throughline.workflow;

/**
 * 工作流循环上限策略。技术方案 §2.2 要求所有自动循环都有明确守卫条件和最大轮次。
 *
 * @param maxAutoRevisionRounds    同一需求基线下自动修订最大轮次（方案 §7.7 默认三轮）
 * @param maxAutoConsultations     自动咨询最大次数（方案 §7.4 默认两次）
 * @param maxOnDemandConsultations 按需咨询的项目级次数上限
 * @param maxDraftFixAttempts      一次编写周期内结构返工最大次数（方案未定义，默认三次）
 * @param maxRevisionFixAttempts   一次修订轮次内结构返工最大次数（方案未定义，默认三次）
 * @param maxFailureRetries        同一需求基线下系统自动失败重试最大次数（方案未定义，默认三次；人工重试不计入）
 */
public record WorkflowPolicy(
        int maxAutoRevisionRounds,
        int maxAutoConsultations,
        int maxOnDemandConsultations,
        int maxDraftFixAttempts,
        int maxRevisionFixAttempts,
        int maxFailureRetries) {

    public WorkflowPolicy {
        requireAtLeast(maxAutoRevisionRounds, 1, "maxAutoRevisionRounds");
        requireAtLeast(maxAutoConsultations, 0, "maxAutoConsultations");
        requireAtLeast(maxOnDemandConsultations, 0, "maxOnDemandConsultations");
        requireAtLeast(maxDraftFixAttempts, 1, "maxDraftFixAttempts");
        requireAtLeast(maxRevisionFixAttempts, 1, "maxRevisionFixAttempts");
        requireAtLeast(maxFailureRetries, 0, "maxFailureRetries");
    }

    public static WorkflowPolicy defaults() {
        return new WorkflowPolicy(3, 2, 5, 3, 3, 3);
    }

    private static void requireAtLeast(int value, int minimum, String name) {
        if (value < minimum) {
            throw new IllegalArgumentException(name + " 必须 >= " + minimum);
        }
    }
}