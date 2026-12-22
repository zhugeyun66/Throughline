package io.throughline.application.contract;

/**
 * 版本化输出契约的引用：契约标识 + 契约版本（技术方案 §5.3）。
 *
 * <p>契约版本不可变：字段变化必须发布新版本，平台按版本加载对应的 JSON Schema。
 * 版本不支持时校验失败并只重试当前 Agent 步骤，不推进工作流。
 */
public record ContractRef(String contractId, String version) {

    /** 需求分析结果。 */
    public static final ContractRef REQUIREMENT_ANALYSIS = new ContractRef("requirement-analysis", "1.0.0");

    /** 产品方案建议。 */
    public static final ContractRef PRODUCT_DESIGN_ADVICE = new ContractRef("product-design-advice", "1.0.0");

    /** PRD 编写 / 修订结果。 */
    public static final ContractRef PRD_DRAFT = new ContractRef("prd-draft", "1.0.0");

    /** PRD 评审 / 复查结果。 */
    public static final ContractRef PRD_REVIEW = new ContractRef("prd-review", "1.0.0");

    /** 产品需求专家咨询结果。 */
    public static final ContractRef EXPERT_CONSULTATION = new ContractRef("expert-consultation", "1.0.0");

    public ContractRef {
        if (contractId == null || contractId.isBlank()) {
            throw new IllegalArgumentException("contractId 不能为空");
        }
        if (version == null || version.isBlank()) {
            throw new IllegalArgumentException("version 不能为空");
        }
    }

    /** 类路径上的 Schema 资源位置。 */
    public String resourcePath() {
        return "contracts/" + contractId + "-" + version + ".json";
    }

    @Override
    public String toString() {
        return contractId + ":" + version;
    }
}
