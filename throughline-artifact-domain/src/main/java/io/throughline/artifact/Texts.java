package io.throughline.artifact;

/**
 * 领域内部文本校验工具。
 */
final class Texts {

    private Texts() {
    }

    static String requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
        return value;
    }
}