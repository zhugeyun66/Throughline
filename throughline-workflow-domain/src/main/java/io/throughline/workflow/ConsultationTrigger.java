package io.throughline.workflow;

/**
 * 专家咨询触发点，对应技术方案 §7.4 的三个咨询点。
 */
public enum ConsultationTrigger {

    /** 起草前会诊，自动触发。 */
    PRE_DRAFT(true),

    /** 编写中按需咨询，人工触发。 */
    ON_DEMAND(false),

    /** 提交前自检，自动触发。 */
    PRE_SUBMIT(true);

    private final boolean automatic;

    ConsultationTrigger(boolean automatic) {
        this.automatic = automatic;
    }

    /** 是否自动触发。自动咨询只能由工作流服务发起，并受自动咨询次数上限约束。 */
    public boolean isAutomatic() {
        return automatic;
    }
}