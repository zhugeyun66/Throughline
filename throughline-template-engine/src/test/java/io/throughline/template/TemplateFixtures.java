package io.throughline.template;

import io.throughline.artifact.TemplateVersion;
import io.throughline.artifact.TemplateVersion.SectionRequirement;
import io.throughline.artifact.TemplateVersion.SectionRule;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 测试夹具：最小模板（用于逐项校验测试）与标准模板（技术方案 §8.2 推荐骨架）。
 */
final class TemplateFixtures {

    static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");
    static final String VERSION = "TPL-v1.0";
    static final List<String> FUNCTIONAL_FIELDS =
            List.of("编号", "来源", "优先级", "前置条件", "主流程", "规则", "异常", "验收", "依赖");

    private TemplateFixtures() {
    }

    /** 三章节最小模板：文档信息、功能需求（带条目字段）、条件章节。 */
    static TemplateVersion miniTemplate() {
        return TemplateVersion.publish(
                "prd-mini",
                VERSION,
                "# 骨架",
                List.of(
                        rule("document_info", "文档信息", SectionRequirement.REQUIRED, 0, null, List.of()),
                        rule("functional_requirements", "功能需求", SectionRequirement.REQUIRED, 1, null,
                                List.of("编号", "验收")),
                        rule("data_integrations", "数据与集成", SectionRequirement.CONDITIONAL, 2, "涉及外部系统时",
                                List.of())),
                "写作规范：条目写作三级标题，字段写作 `- 字段：值`，交叉引用写作 [[编号]]。",
                "示例 PRD",
                List.of("必备章节齐全", "编号不重复", "引用有效"),
                "测试模板",
                null,
                NOW);
    }

    static Map<String, String> miniContents(TemplateVersion template) {
        Map<String, String> contents = new LinkedHashMap<>();
        contents.put("document_info", declaration(template));
        contents.put("functional_requirements", "### F-01 用户登录\n- 编号：F-01\n- 验收：登录成功进入首页");
        contents.put("data_integrations", "不适用：本期不涉及外部系统");
        return contents;
    }

    /** 通过渲染器生成的最小合法文档。 */
    static String miniDocument() {
        TemplateVersion template = miniTemplate();
        return TemplateRenderer.render(template, "示例 PRD", miniContents(template));
    }

    /** 技术方案 §8.2 推荐的标准骨架。 */
    static TemplateVersion standardTemplate() {
        return TemplateVersion.publish(
                "prd-standard",
                VERSION,
                "# 标准 PRD 骨架",
                List.of(
                        rule("document_info", "文档信息", SectionRequirement.REQUIRED, 0, null, List.of()),
                        rule("background_goals", "背景与目标", SectionRequirement.REQUIRED, 1, null, List.of()),
                        rule("users_scenarios", "用户与场景", SectionRequirement.REQUIRED, 2, null, List.of()),
                        rule("scope", "范围边界", SectionRequirement.REQUIRED, 3, null, List.of()),
                        rule("solution_overview", "总体方案", SectionRequirement.REQUIRED, 4, null, List.of()),
                        rule("functional_requirements", "功能需求", SectionRequirement.REQUIRED, 5, null, FUNCTIONAL_FIELDS),
                        rule("business_rules_states", "业务规则与状态", SectionRequirement.REQUIRED, 6, null, List.of()),
                        rule("data_integrations", "数据与集成", SectionRequirement.CONDITIONAL, 7,
                                "涉及外部系统或数据迁移时", List.of()),
                        rule("non_functional", "非功能要求", SectionRequirement.REQUIRED, 8, null, List.of()),
                        rule("exceptions_boundaries", "异常与边界", SectionRequirement.REQUIRED, 9, null, List.of()),
                        rule("risks_assumptions", "风险、假设与依赖", SectionRequirement.REQUIRED, 10, null, List.of()),
                        rule("open_questions", "未决事项", SectionRequirement.REQUIRED, 11, null, List.of()),
                        rule("change_history", "变更记录", SectionRequirement.REQUIRED, 12, null, List.of())),
                "写作规范：条目写作三级标题，字段写作 `- 字段：值`，交叉引用写作 [[编号]]。",
                "示例 PRD",
                List.of("必备章节齐全", "条件章节不适用需说明原因", "编号不重复", "引用有效"),
                "首次发布",
                null,
                NOW);
    }

    static Map<String, String> standardContents(TemplateVersion template) {
        Map<String, String> contents = new LinkedHashMap<>();
        contents.put("document_info", declaration(template) + "\n- PRD 版本：PRD-v1.0\n- 状态：评审中"
                + "\n- 需求基线版本：REQ-v1.0");
        contents.put("background_goals", "解决线下需求评审效率低的问题。\n\n成功衡量：评审周期缩短 30%。");
        contents.put("users_scenarios", "角色：产品经理、评审员。\n\n核心任务：编写并评审 PRD。");
        contents.put("scope", "本期范围：需求澄清到 PRD 导出。\n\n非目标：代码生成。");
        contents.put("solution_overview", "工作流引擎控制阶段，Agent 只在阶段内工作。");
        contents.put("functional_requirements", String.join("\n\n",
                "### F-01 用户登录\n"
                        + "- 编号：F-01\n"
                        + "- 来源：[[S-1]]\n"
                        + "- 优先级：P0\n"
                        + "- 前置条件：用户已注册\n"
                        + "- 主流程：1. 输入账号密码 2. 校验 3. 进入首页\n"
                        + "- 规则：连续失败 5 次锁定 15 分钟\n"
                        + "- 异常：网络超时提示重试\n"
                        + "- 验收：登录成功进入首页\n"
                        + "- 依赖：无",
                "### F-02 导出报告\n"
                        + "- 编号：F-02\n"
                        + "- 来源：[[S-1]]\n"
                        + "- 优先级：P1\n"
                        + "- 前置条件：已登录\n"
                        + "- 主流程：1. 点击导出 2. 生成文件\n"
                        + "- 规则：单次最多 10000 行\n"
                        + "- 异常：超限提示\n"
                        + "- 验收：导出文件可下载\n"
                        + "- 依赖：[[F-01]]"));
        contents.put("business_rules_states", "冻结后的需求基线是 PRD 编写的唯一范围依据。");
        contents.put("data_integrations", "不适用：本期不涉及外部系统");
        contents.put("non_functional", "PRD 导出耗时不超过 5 秒。");
        contents.put("exceptions_boundaries", "Agent 超时由 Worker 重试，超过上限进入失败状态。");
        contents.put("risks_assumptions", "假设：Codex 与 WorkBuddy 提供稳定接口。");
        contents.put("open_questions", "无未决事项。");
        contents.put("change_history", "- PRD-v1.0：首次编写");
        return contents;
    }

    static String standardDocument() {
        TemplateVersion template = standardTemplate();
        return TemplateRenderer.render(template, "示例产品 PRD", standardContents(template));
    }

/** 模拟作者导入的“脏”文档：章节乱序、标题带编号、没有锚点；正文与标准内容一致。 */
    static String messyStandardImport(TemplateVersion template) {
        Map<String, String> contents = standardContents(template);
        List<String> keys = new ArrayList<>(contents.keySet());
        Collections.shuffle(keys, new Random(20261221L));
        StringBuilder builder = new StringBuilder("# 示例产品 PRD\n");
        int number = 1;
        for (String key : keys) {
            String title = template.sectionRule(key).orElseThrow().title();
            builder.append("\n## ").append(number++).append(". ").append(title).append("\n\n")
                    .append(contents.get(key)).append('\n');
        }
        return builder.toString();
    }
    private static String declaration(TemplateVersion template) {
        return "- 模板版本：" + template.version() + "\n- 模板哈希：" + template.sha256().hex();
    }

    private static SectionRule rule(
            String key, String title, SectionRequirement requirement, int order, String condition, List<String> fields) {
        return new SectionRule(key, title, requirement, order, condition, fields);
    }
}