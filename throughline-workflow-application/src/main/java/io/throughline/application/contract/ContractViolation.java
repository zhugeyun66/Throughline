package io.throughline.application.contract;

import java.util.Objects;

/**
 * 一条契约校验问题。
 *
 * @param pointer 问题位置，例如 {@code $.items[0].statement}
 * @param code    问题编码
 * @param message 可读说明
 */
public record ContractViolation(String pointer, String code, String message) {

    public ContractViolation {
        Objects.requireNonNull(pointer, "pointer");
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(message, "message");
    }

    public static ContractViolation of(String pointer, String code, String message) {
        return new ContractViolation(pointer, code, message);
    }

    @Override
    public String toString() {
        return pointer + " [" + code + "] " + message;
    }
}
