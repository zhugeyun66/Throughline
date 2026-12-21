package io.throughline.workflow;

import java.util.Objects;

/**
 * 门禁判定结果。
 *
 * @param allowed             是否放行
 * @param code                拒绝时的门禁编码
 * @param message             拒绝说明
 * @param overridableByHuman  是否允许人工越过（仅用于自动循环上限；人工越过会写入事件留痕）
 */
public record GuardDecision(boolean allowed, String code, String message, boolean overridableByHuman) {

    private static final GuardDecision ALLOW = new GuardDecision(true, null, null, false);

    public GuardDecision {
        if (!allowed && (code == null || code.isBlank())) {
            throw new IllegalArgumentException("拒绝时必须提供门禁编码");
        }
    }

    public static GuardDecision allow() {
        return ALLOW;
    }

    /** 拒绝，且不允许人工越过。 */
    public static GuardDecision deny(String code, String message) {
        return new GuardDecision(false, requireText(code), requireText(message), false);
    }

    /** 拒绝自动循环，人工可以显式越过并留痕。 */
    public static GuardDecision denyLoopLimit(String code, String message) {
        return new GuardDecision(false, requireText(code), requireText(message), true);
    }

    private static String requireText(String value) {
        Objects.requireNonNull(value, "value");
        if (value.isBlank()) {
            throw new IllegalArgumentException("不能为空");
        }
        return value;
    }
}