package io.throughline.application.contract;

import java.util.List;
import java.util.Map;

/**
 * PRD 编写 / 修订结果契约（技术方案 §5.3、§8.3）。
 *
 * <p>两种接入方式：结构化模式按 {@code sectionKey} 返回章节内容，由平台渲染模板外壳；
 * 导入模式直接返回受模板约束的 Markdown，由平台只规范化外壳。
 *
 * @param contractVersion          契约版本
 * @param mode                     STRUCTURED / IMPORT
 * @param documentTitle            文档标题
 * @param sections                 章节键到章节内容，仅结构化模式
 * @param markdown                 完整 Markdown，仅导入模式
 * @param coverage                 需求覆盖关系
 * @param assumptions              假设
 * @param openItems                未决事项
 * @param expertAdviceDispositions 专家意见处置
 * @param scopeAdditions           超出版本范围、进入待批准区的建议
 * @param changeSummary            本次变更说明
 */
public record PrdDraftResult(
        String contractVersion,
        String mode,
        String documentTitle,
        Map<String, String> sections,
        String markdown,
        List<Coverage> coverage,
        List<String> assumptions,
        List<OpenItem> openItems,
        List<AdviceDisposition> expertAdviceDispositions,
        List<ScopeAddition> scopeAdditions,
        String changeSummary) {

    /**
     * 需求覆盖关系。
     *
     * @param requirementId 需求条目编号
     * @param sectionKeys   覆盖该需求的章节键
     */
    public record Coverage(String requirementId, List<String> sectionKeys) {
    }

    /**
     * 未决事项。
     *
     * @param itemId   条目编号
     * @param question 问题
     * @param impact   影响
     * @param owner    责任方
     */
    public record OpenItem(String itemId, String question, String impact, String owner) {
    }

    /**
     * 专家意见处置：只能是已采纳或未采纳并说明原因；需要用户决定的意见在咨询阶段就已升级。
     *
     * @param consultationId 咨询编号
     * @param disposition    ADOPTED / REJECTED_WITH_REASON
     * @param reason         处置原因
     */
    public record AdviceDisposition(String consultationId, String disposition, String reason) {
    }

    /**
     * 超出版本范围的建议：只进入待批准区，不写入 PRD 正文。
     *
     * @param description 建议内容
     * @param reason      理由
     */
    public record ScopeAddition(String description, String reason) {
    }
}
