package io.throughline.application.fake;

import io.throughline.application.contract.ExpertConsultationResult;
import io.throughline.application.contract.PrdDraftResult;
import io.throughline.application.contract.PrdReviewResult;
import io.throughline.application.contract.RequirementAnalysisResult;
import io.throughline.application.support.Json;
import io.throughline.application.template.StandardPrdTemplate;
import io.throughline.artifact.AgentRun;
import io.throughline.artifact.TemplateVersion;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 标准闭环脚本：澄清 → 冻结 → 编写 → 专家咨询 → 结构校验 → 评审 → 修订 → 复查 → 验收。
 *
 * <p>脚本内容与模板版本绑定（文档信息必须声明模板版本与哈希），用于端到端测试与本地演示；
 * 不代表真实 Agent 的输出质量。
 */
public final class ClosedLoopScript {

    /** 需求条目编号：范围。 */
    public static final String SCOPE_ID = "S-1";

    /** 需求条目编号：非目标。 */
    public static final String NON_GOAL_ID = "N-1";

    /** 需求条目编号：功能需求。 */
    public static final String FUNCTIONAL_ID = "F-1";

    /** 首轮评审问题编号。 */
    public static final String FINDING_ID = "R-1";

    /** 首轮澄清问题编号。 */
    public static final String QUESTION_ID = "Q-1";

    private ClosedLoopScript() {
    }

    /** 构造一次完整闭环（含一轮自动修订）的可回放脚本。 */
    public static FakeAgentScript happyPath(TemplateVersion template) {
        return FakeAgentScript.of(List.of(
                new FakeAgentScript.Entry(
                        AgentRun.Role.REQUIREMENT_ANALYST,
                        "requirement-analysis",
                        List.of(
                                ScriptedReply.json(Json.toJson(analysisWithQuestion())),
                                ScriptedReply.json(Json.toJson(analysisReady())))),
                new FakeAgentScript.Entry(
                        AgentRun.Role.PRODUCT_EXPERT,
                        "expert-consultation",
                        List.of(ScriptedReply.json(Json.toJson(consultation())))),
                new FakeAgentScript.Entry(
                        AgentRun.Role.PRD_AUTHOR,
                        "prd-drafting",
                        List.of(ScriptedReply.json(Json.toJson(draft(template, "首次编写"))))),
                new FakeAgentScript.Entry(
                        AgentRun.Role.PRD_REVIEWER,
                        "prd-review",
                        List.of(
                                ScriptedReply.json(Json.toJson(reviewWithDefect())),
                                ScriptedReply.json(Json.toJson(reviewResolved())))),
                new FakeAgentScript.Entry(
                        AgentRun.Role.PRD_AUTHOR,
                        "prd-revision",
                        List.of(ScriptedReply.json(Json.toJson(draft(template, "按评审意见修订")))))));
    }

    /** 第一轮需求分析：提出一个澄清问题。 */
    public static RequirementAnalysisResult analysisWithQuestion() {
        return new RequirementAnalysisResult(
                "1.0.0",
                "理解：用户需要一个可评审的 PRD 协作流程。",
                items(),
                List.of(new RequirementAnalysisResult.Question(
                        QUESTION_ID,
                        "登录失败是否锁定账号？",
                        "影响安全规则与验收方式",
                        List.of("锁定 15 分钟", "不锁定"),
                        "不明确则无法给出可验证验收条件",
                        "锁定 15 分钟",
                        true)),
                List.of("假设：单租户部署"),
                List.of());
    }

    /** 第二轮需求分析：问题已回答，基线满足冻结前置条件。 */
    public static RequirementAnalysisResult analysisReady() {
        return new RequirementAnalysisResult(
                "1.0.0",
                "理解：需求已澄清，可冻结。",
                items(),
                List.of(),
                List.of("假设：单租户部署"),
                List.of(new RequirementAnalysisResult.Change(FUNCTIONAL_ID, "MODIFIED", "补充锁定规则")));
    }

    /** 专家咨询：不引出新决策。 */
    public static ExpertConsultationResult consultation() {
        return new ExpertConsultationResult(
                "1.0.0",
                "起草前会诊",
                "建议补充登录超时的异常分支",
                "历史项目经验",
                "范围可能扩大",
                List.of(FUNCTIONAL_ID),
                List.of("functional_requirements"),
                false,
                null);
    }

    /** PRD 编写 / 修订结果：结构化模式，覆盖全部模板章节。 */
    public static PrdDraftResult draft(TemplateVersion template, String changeSummary) {
        return new PrdDraftResult(
                "1.0.0",
                "STRUCTURED",
                "示例产品 PRD",
                sections(template),
                null,
                List.of(
                        new PrdDraftResult.Coverage(SCOPE_ID, List.of("scope")),
                        new PrdDraftResult.Coverage(NON_GOAL_ID, List.of("scope")),
                        new PrdDraftResult.Coverage(FUNCTIONAL_ID, List.of("functional_requirements"))),
                List.of("假设：单租户部署"),
                List.of(),
                List.of(),
                List.of(),
                changeSummary);
    }

    /** 首轮评审：提出一个 MAJOR 问题。 */
    public static PrdReviewResult reviewWithDefect() {
        return new PrdReviewResult(
                "1.0.0",
                "发现一处异常分支缺失。",
                List.of(new PrdReviewResult.Finding(
                        FINDING_ID,
                        "MISSING_EXCEPTION",
                        "MAJOR",
                        List.of(FUNCTIONAL_ID),
                        "PRD 功能需求 F-01 异常字段",
                        "缺少登录超时的处理分支",
                        "补充超时提示与重试规则")),
                List.of(),
                List.of(),
                null);
    }

    /** 复查：确认首轮问题已关闭。 */
    public static PrdReviewResult reviewResolved() {
        return new PrdReviewResult(
                "1.0.0",
                "上一轮问题已关闭，未发现新问题。",
                List.of(),
                List.of(new PrdReviewResult.Resolution(FINDING_ID, "已补充超时提示与重试规则")),
                List.of(),
                null);
    }

    private static List<RequirementAnalysisResult.Item> items() {
        return List.of(
                new RequirementAnalysisResult.Item(
                        SCOPE_ID, "SCOPE", "本期范围：需求澄清到 PRD 导出", "USER_CONFIRMED", null, false, false),
                new RequirementAnalysisResult.Item(
                        NON_GOAL_ID, "NON_GOAL", "非目标：代码生成", "USER_CONFIRMED", null, false, false),
                new RequirementAnalysisResult.Item(
                        FUNCTIONAL_ID,
                        "FUNCTIONAL",
                        "用户可以使用账号密码登录",
                        "USER_CONFIRMED",
                        new RequirementAnalysisResult.Acceptance("登录成功进入首页", true, false),
                        false,
                        false));
    }

    private static Map<String, String> sections(TemplateVersion template) {
        Map<String, String> sections = new LinkedHashMap<>();
        sections.put("document_info", StandardPrdTemplate.declaration(template)
                + "\n- PRD 版本：PRD-v1.0\n- 状态：评审中\n- 需求基线版本：REQ-v1.0");
        sections.put("background_goals", "解决线下需求评审效率低的问题。\n\n成功衡量：评审周期缩短 30%。");
        sections.put("users_scenarios", "角色：产品经理、评审员。\n\n核心任务：编写并评审 PRD。");
        sections.put("scope", "本期范围：需求澄清到 PRD 导出。\n\n非目标：代码生成。");
        sections.put("solution_overview", "工作流引擎控制阶段，Agent 只在阶段内工作。");
        sections.put("functional_requirements", String.join("\n\n",
                "### F-01 用户登录\n"
                        + "- 编号：F-01\n"
                        + "- 来源：[[F-1]]\n"
                        + "- 优先级：P0\n"
                        + "- 前置条件：用户已注册\n"
                        + "- 主流程：1. 输入账号密码 2. 校验 3. 进入首页\n"
                        + "- 规则：连续失败 5 次锁定 15 分钟\n"
                        + "- 异常：网络超时提示重试\n"
                        + "- 验收：登录成功进入首页\n"
                        + "- 依赖：无"));
        sections.put("business_rules_states", "冻结后的需求基线是 PRD 编写的唯一范围依据。");
        sections.put("data_integrations", "不适用：本期不涉及外部系统");
        sections.put("non_functional", "PRD 导出耗时不超过 5 秒。");
        sections.put("exceptions_boundaries", "Agent 超时由 Worker 重试，超过上限进入失败状态。");
        sections.put("risks_assumptions", "假设：Codex 与 WorkBuddy 提供稳定接口。");
        sections.put("open_questions", "无未决事项。");
        sections.put("change_history", "- PRD-v1.0：首次编写");
        return sections;
    }
}
