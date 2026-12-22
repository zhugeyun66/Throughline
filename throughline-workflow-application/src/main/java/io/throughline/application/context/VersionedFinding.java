package io.throughline.application.context;

import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.ReviewFinding;
import java.util.Objects;

/**
 * 带所属 PRD 版本的评审问题：问题按 PRD 版本归档，状态更新要写回原版本。
 *
 * @param prdVersion 问题所属的 PRD 版本
 * @param finding    评审问题
 */
public record VersionedFinding(ArtifactVersion prdVersion, ReviewFinding finding) {

    public VersionedFinding {
        Objects.requireNonNull(prdVersion, "prdVersion");
        Objects.requireNonNull(finding, "finding");
    }
}
