package io.throughline.template.export;

import io.throughline.artifact.ArtifactVersion;
import java.time.Instant;
import java.util.Objects;

/**
 * 导出文件头部的可追溯版本信息（技术方案 §7.8、§15）。
 *
 * @param prdVersion                 导出的 PRD 版本
 * @param requirementBaselineVersion 绑定的需求基线版本
 * @param templateVersion            工作流快照的模板版本
 * @param exportedAt                 导出时间
 * @param contentSha256              PRD 原始内容哈希
 */
public record ExportMetadata(
        ArtifactVersion prdVersion,
        String requirementBaselineVersion,
        String templateVersion,
        Instant exportedAt,
        String contentSha256) {

    public ExportMetadata {
        Objects.requireNonNull(prdVersion, "prdVersion");
        requireText(requirementBaselineVersion, "requirementBaselineVersion");
        requireText(templateVersion, "templateVersion");
        Objects.requireNonNull(exportedAt, "exportedAt");
        requireText(contentSha256, "contentSha256");
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
