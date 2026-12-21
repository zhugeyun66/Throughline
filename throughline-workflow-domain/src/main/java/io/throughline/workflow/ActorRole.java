package io.throughline.workflow;

/**
 * 允许触发状态迁移的角色。
 *
 * <p>Agent 不在角色列表中：Agent 只能产出候选结果，由工作流服务以 {@link #SYSTEM} 身份提交命令。
 * 角色与权限对应关系见技术方案 §15。
 */
public enum ActorRole {

    PROJECT_MEMBER(true),
    PRODUCT_DECISION_MAKER(true),
    TEMPLATE_ADMIN(true),
    SYSTEM(false);

    private final boolean human;

    ActorRole(boolean human) {
        this.human = human;
    }

    /** 是否人工触发。自动循环上限只约束非人工触发者。 */
    public boolean isHuman() {
        return human;
    }
}