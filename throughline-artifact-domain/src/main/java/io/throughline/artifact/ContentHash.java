package io.throughline.artifact;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/**
 * 内容的 sha256 摘要。每次产物修订都保存 sha256，用于回答“这份内容是否被改过”（技术方案 §5.2）。
 */
public record ContentHash(String hex) {

    private static final int HEX_LENGTH = 64;

    public ContentHash {
        Objects.requireNonNull(hex, "hex");
        if (hex.length() != HEX_LENGTH || !hex.matches("[0-9a-f]{" + HEX_LENGTH + "}")) {
            throw new IllegalArgumentException("sha256 必须是 64 位小写十六进制");
        }
    }

    public static ContentHash of(String content) {
        Objects.requireNonNull(content, "content");
        return of(content.getBytes(StandardCharsets.UTF_8));
    }

    public static ContentHash of(byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return new ContentHash(HexFormat.of().formatHex(digest.digest(bytes)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("运行环境不支持 SHA-256", e);
        }
    }

    @Override
    public String toString() {
        return hex;
    }
}