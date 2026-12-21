package io.throughline.persistence.support;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * JDBC 时间参数转换：pgjdbc 无法从 {@link Instant} 推断 SQL 类型，统一绑定为 {@link OffsetDateTime}（timestamptz）。
 */
public final class SqlTime {

    private SqlTime() {
    }

    public static OffsetDateTime of(Instant instant) {
        return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
