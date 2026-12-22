package io.throughline.external;

/**
 * 服务端密钥提供者：密钥只在服务端保存，不下发浏览器、不写入提示词或请求载荷（技术方案 §11.1、§15）。
 */
@FunctionalInterface
public interface SecretSupplier {

    /** 认证头的值，例如 {@code Bearer ***}。 */
    String authorizationHeader();
}
