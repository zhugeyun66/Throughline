package io.throughline.artifact;

import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 产物版本，格式为 {@code <前缀>-v<主>.<次>}，例如 {@code REQ-v1.0}、{@code PRD-v1.1}。
 *
 * <p>每类产物有独立版本线；修订产生新版本，不覆盖旧版本（技术方案 §5.2）。
 */
public record ArtifactVersion(ArtifactType type, int major, int minor) implements Comparable<ArtifactVersion> {

    private static final Pattern PATTERN = Pattern.compile("^([A-Z]{3})-v(\\d+)\\.(\\d+)$");

    public ArtifactVersion {
        Objects.requireNonNull(type, "type");
        if (major < 0 || minor < 0) {
            throw new IllegalArgumentException("版本号不能为负数");
        }
    }

    public static ArtifactVersion of(ArtifactType type, int major, int minor) {
        return new ArtifactVersion(type, major, minor);
    }

    /** 解析版本字符串；格式必须与 {@link #toString()} 完全一致。 */
    public static ArtifactVersion parse(String value) {
        Texts.requireText(value, "version");
        Matcher matcher = PATTERN.matcher(value);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("版本格式非法：" + value);
        }
        ArtifactVersion version = new ArtifactVersion(
                ArtifactType.byVersionPrefix(matcher.group(1)),
                Integer.parseInt(matcher.group(2)),
                Integer.parseInt(matcher.group(3)));
        if (!version.toString().equals(value)) {
            throw new IllegalArgumentException("版本格式非法：" + value);
        }
        return version;
    }

    /** 同一版本线上的下一个修订版本。 */
    public ArtifactVersion nextMinor() {
        return new ArtifactVersion(type, major, minor + 1);
    }

    /** 下一个主版本。 */
    public ArtifactVersion nextMajor() {
        return new ArtifactVersion(type, major + 1, 0);
    }

    public boolean isAfter(ArtifactVersion other) {
        return compareTo(other) > 0;
    }

    @Override
    public int compareTo(ArtifactVersion other) {
        Objects.requireNonNull(other, "other");
        if (other.type() != type) {
            throw new IllegalArgumentException("不同类型产物的版本不能比较：" + type + " 与 " + other.type());
        }
        int byMajor = Integer.compare(major, other.major);
        return byMajor != 0 ? byMajor : Integer.compare(minor, other.minor);
    }

    @Override
    public String toString() {
        return type.versionPrefix() + "-v" + major + "." + minor;
    }
}