package io.throughline.persistence;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * 嵌入式 PostgreSQL 单例：同一 JVM 内的集成测试共享一个实例。
 */
final class PostgresTestSupport {

    private static final EmbeddedPostgres INSTANCE = start();

    private PostgresTestSupport() {
    }

    static EmbeddedPostgres instance() {
        return INSTANCE;
    }

    private static EmbeddedPostgres start() {
        try {
            EmbeddedPostgres postgres = EmbeddedPostgres.start();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    postgres.close();
                } catch (IOException ignored) {
                    // JVM 退出阶段忽略关闭异常
                }
            }));
            return postgres;
        } catch (IOException e) {
            throw new UncheckedIOException("无法启动 embedded-postgres", e);
        }
    }
}
