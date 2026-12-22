package io.throughline.springai.config;

import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Spring AI 可选增强配置总入口（技术方案 §10.5）。
 *
 * <p>总开关 {@code throughline.ai.enabled} 默认关闭；关闭时不注册任何模型、RAG、MCP 或 AI 观测 Bean，
 * 核心工作流与导出能力完全不受影响。各子能力还有独立开关。
 */
@ConfigurationProperties(prefix = "throughline.ai")
public record AiProperties(boolean enabled, Model model, Rag rag, Tools tools, Observation observation) {

    public AiProperties {
        model = model == null ? new Model(false, 0.0, 0.0) : model;
        rag = rag == null
                ? new Rag(false, "pgvector", 5, 0.35, 600, 80, 20, 1536)
                : rag;
        tools = tools == null ? new Tools(false, 60, 60) : tools;
        observation = observation == null ? new Observation(true) : observation;
    }

    /**
     * 直连模型与结构化输出。
     *
     * @param enabled                    是否启用
     * @param promptPricePer1kTokens     输入 Token 单价（用于费用估算，0 表示不估算）
     * @param completionPricePer1kTokens 输出 Token 单价
     */
    public record Model(boolean enabled, double promptPricePer1kTokens, double completionPricePer1kTokens) {

        public Model {
            if (promptPricePer1kTokens < 0 || completionPricePer1kTokens < 0) {
                throw new IllegalArgumentException("Token 单价不能为负数");
            }
        }
    }

    /**
     * 知识 ETL 与向量检索。
     *
     * @param enabled             是否启用
     * @param vectorStore         向量存储：{@code pgvector} 或 {@code simple}（内存，仅用于本地演示与测试）
     * @param topK                默认返回条数
     * @param similarityThreshold 相似度阈值，低于阈值的片段不返回
     * @param chunkSize           切片最大字符数
     * @param chunkOverlap        相邻切片重叠字符数
     * @param maxCandidates       向量检索过量取样上限（用于权限/版本过滤后仍能取满）
     * @param dimensions          向量维度（pgvector 建表用）
     */
    public record Rag(
            boolean enabled,
            String vectorStore,
            int topK,
            double similarityThreshold,
            int chunkSize,
            int chunkOverlap,
            int maxCandidates,
            int dimensions) {

        public Rag {
            vectorStore = vectorStore == null || vectorStore.isBlank()
                    ? "pgvector"
                    : vectorStore.trim().toLowerCase(Locale.ROOT);
            if (!vectorStore.equals("pgvector") && !vectorStore.equals("simple")) {
                throw new IllegalArgumentException("vectorStore 只支持 pgvector 或 simple：" + vectorStore);
            }
            if (topK < 1 || topK > 50) {
                throw new IllegalArgumentException("topK 必须在 1 到 50 之间");
            }
            if (similarityThreshold < 0.0 || similarityThreshold > 1.0) {
                throw new IllegalArgumentException("similarityThreshold 必须在 0 到 1 之间");
            }
            if (chunkSize < 20 || chunkSize > 8000) {
                throw new IllegalArgumentException("chunkSize 必须在 20 到 8000 之间");
            }
            if (chunkOverlap < 0 || chunkOverlap >= chunkSize) {
                throw new IllegalArgumentException("chunkOverlap 必须在 0 到 chunkSize-1 之间");
            }
            if (maxCandidates < topK || maxCandidates > 200) {
                throw new IllegalArgumentException("maxCandidates 必须不小于 topK 且不超过 200");
            }
            if (dimensions < 1 || dimensions > 16000) {
                throw new IllegalArgumentException("dimensions 必须在 1 到 16000 之间");
            }
        }
    }

    /**
     * 只读 MCP 工具网关。
     *
     * @param enabled               是否启用
     * @param rateLimitPerMinute    每个「操作人 + 工具」在窗口内的调用上限
     * @param rateLimitWindowSeconds 限流窗口秒数
     */
    public record Tools(boolean enabled, int rateLimitPerMinute, int rateLimitWindowSeconds) {

        public Tools {
            if (rateLimitPerMinute < 1 || rateLimitPerMinute > 10000) {
                throw new IllegalArgumentException("rateLimitPerMinute 必须在 1 到 10000 之间");
            }
            if (rateLimitWindowSeconds < 1 || rateLimitWindowSeconds > 3600) {
                throw new IllegalArgumentException("rateLimitWindowSeconds 必须在 1 到 3600 之间");
            }
        }
    }

    /**
     * AI 观测。
     *
     * @param enabled 是否启用观测指标（默认 true；仅在总开关与对应子能力开启时生效）
     */
    public record Observation(boolean enabled) {
    }
}
