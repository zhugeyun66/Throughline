package io.throughline.external;

import io.throughline.artifact.ContentHash;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * 文件系统交接包存储：每个交接包一个目录，包含 {@code package.json} 与人工导入的 {@code result.json}。
 *
 * <p>导出幂等（同一幂等键复用同一目录），导入校验输入摘要并记录操作人与时间。
 */
public final class FileHandoffStore implements HandoffStore {

    private final Path root;

    public FileHandoffStore(Path root) {
        this.root = Objects.requireNonNull(root, "root");
    }

    @Override
    public synchronized HandoffPackage export(ExternalAgentRequest request, String instructions, Instant now) {
        String packageId = packageIdOf(request.idempotencyKey());
        Path directory = root.resolve(packageId);
        Path packageFile = directory.resolve("package.json");
        try {
            if (Files.exists(packageFile)) {
                return readPackage(Files.readString(packageFile, StandardCharsets.UTF_8));
            }
            Files.createDirectories(directory);
            HandoffPackage handoff = new HandoffPackage(
                    packageId,
                    request.connectorId(),
                    request.projectId(),
                    request.workflowId(),
                    request.role(),
                    request.taskId(),
                    request.idempotencyKey(),
                    ContentHash.of(request.inputPackage()).hex(),
                    request.inputPackage(),
                    instructions == null ? "" : instructions,
                    now);
            Files.writeString(packageFile, ExternalAgentJson.toJson(handoff), StandardCharsets.UTF_8);
            return handoff;
        } catch (IOException e) {
            throw new IllegalStateException("交接包导出失败：" + packageId, e);
        }
    }

    @Override
    public synchronized Optional<ImportedHandoff> findImported(String idempotencyKey) {
        Path resultFile = root.resolve(packageIdOf(idempotencyKey)).resolve("result.json");
        if (!Files.exists(resultFile)) {
            return Optional.empty();
        }
        try {
            return Optional.of(ExternalAgentJson.mapper()
                    .readValue(Files.readString(resultFile, StandardCharsets.UTF_8), ImportedHandoff.class));
        } catch (IOException e) {
            throw new IllegalStateException("读取导入结果失败：" + idempotencyKey, e);
        }
    }

    @Override
    public synchronized Optional<HandoffPackage> findPackage(String packageId) {
        Path packageFile = root.resolve(packageId).resolve("package.json");
        if (!Files.exists(packageFile)) {
            return Optional.empty();
        }
        try {
            return Optional.of(readPackage(Files.readString(packageFile, StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new IllegalStateException("读取交接包失败：" + packageId, e);
        }
    }

    @Override
    public synchronized ImportedHandoff importResult(String packageId, String payload, String operator, Instant now) {
        Path directory = root.resolve(packageId);
        Path packageFile = directory.resolve("package.json");
        if (!Files.exists(packageFile)) {
            throw new IllegalArgumentException("交接包不存在：" + packageId);
        }
        try {
            HandoffPackage handoff = readPackage(Files.readString(packageFile, StandardCharsets.UTF_8));
            ImportedHandoff imported = new ImportedHandoff(
                    packageId, handoff.idempotencyKey(), handoff.inputDigest(), payload, operator, now);
            Files.writeString(
                    directory.resolve("result.json"), ExternalAgentJson.toJson(imported), StandardCharsets.UTF_8);
            return imported;
        } catch (IOException e) {
            throw new IllegalStateException("交接结果导入失败：" + packageId, e);
        }
    }

    /** 交接包编号：同一幂等键稳定映射到同一目录。 */
    public static String packageIdOf(String idempotencyKey) {
        return "handoff-" + UUID.nameUUIDFromBytes(idempotencyKey.getBytes(StandardCharsets.UTF_8));
    }

    private static HandoffPackage readPackage(String json) throws IOException {
        return ExternalAgentJson.mapper().readValue(json, HandoffPackage.class);
    }
}
