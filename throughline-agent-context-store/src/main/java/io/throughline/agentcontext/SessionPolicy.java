package io.throughline.agentcontext;

import io.throughline.artifact.AgentRun;

/**
 * 会话身份与复用规则（技术方案 §9.4 会话边界）。
 *
 * <p>会话标识由 {@code 角色 + 工作流 + 绑定键} 决定，绑定键的取值规则：
 * <ul>
 *   <li>需求分析师：多轮澄清复用同一绑定键（如 {@code clarify}），直到需求基线冻结或用户明确重新开始。</li>
 *   <li>PRD 作者：绑定需求基线版本与模板版本；同一基线上的修订继承上下文，基线或模板变更后换新键。</li>
 *   <li>PRD 评审员：每轮独立评审使用唯一键（PRD 版本 + 轮次），不复用任何其他角色的会话；
 *       复查显式携带上一轮问题，不依赖隐含会话记忆。</li>
 *   <li>产品需求专家：按一次明确咨询主题建立有界会话。</li>
 *   <li>产品方案顾问：按主题建立会话。</li>
 * </ul>
 */
public final class SessionPolicy {

    private SessionPolicy() {
    }

    /** 计算会话标识：角色 + 项目 + 工作流 + 绑定键，项目维度避免跨项目撞号。 */
    public static String sessionId(SessionRequest request) {
        return prefix(request.role())
                + "-" + sanitize(request.projectId())
                + "-" + request.workflowId()
                + "-" + sanitize(request.binding());
    }

    /** 作者会话绑定键：需求基线版本 + 模板版本。 */
    public static String authorBinding(String baselineVersion, String templateVersion) {
        return sanitize(baselineVersion) + "--" + sanitize(templateVersion);
    }

    /** 评审会话绑定键：被评审的 PRD 版本 + 评审轮次。 */
    public static String reviewerBinding(String prdVersion, int round) {
        return sanitize(prdVersion) + "--round-" + round;
    }

    private static String prefix(AgentRun.Role role) {
        return switch (role) {
            case REQUIREMENT_ANALYST -> "analyst";
            case PRODUCT_DESIGN_ADVISOR -> "advisor";
            case PRD_AUTHOR -> "author";
            case PRD_REVIEWER -> "reviewer";
            case PRODUCT_EXPERT -> "expert";
        };
    }

    private static String sanitize(String binding) {
        String sanitized = binding.replaceAll("[^\\p{L}\\p{N}._-]", "-");
        if (sanitized.isBlank()) {
            throw new IllegalArgumentException("绑定键不能为空白");
        }
        return sanitized.length() > 120 ? sanitized.substring(0, 120) : sanitized;
    }
}
