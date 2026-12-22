package io.throughline.application.contract;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 契约 Schema 注册表：按 {@code contractId + version} 从类路径加载版本化 JSON Schema。
 *
 * <p>未注册的版本视为不支持，由校验器报告 {@code CONTRACT_VERSION_UNSUPPORTED}。
 */
public final class ContractRegistry {

    private final ObjectMapper mapper = new ObjectMapper();
    private final Map<String, Optional<JsonNode>> cache = new ConcurrentHashMap<>();

    /** 加载指定契约版本的 Schema；资源不存在时返回空。 */
    public Optional<JsonNode> schema(ContractRef contract) {
        return cache.computeIfAbsent(contract.resourcePath(), path -> load(path));
    }

    /** 指定契约版本是否受支持。 */
    public boolean supports(ContractRef contract) {
        return schema(contract).isPresent();
    }

    private Optional<JsonNode> load(String resourcePath) {
        try (InputStream stream = Thread.currentThread().getContextClassLoader().getResourceAsStream(resourcePath)) {
            if (stream == null) {
                return Optional.empty();
            }
            return Optional.of(mapper.readTree(stream));
        } catch (IOException e) {
            throw new UncheckedIOException("无法读取契约 Schema：" + resourcePath, e);
        }
    }
}
