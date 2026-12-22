package io.throughline.agentcontext;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * 时间参数转换：pgjdbc 无法从 {@link Instant} 推断 SQL 类型，统一绑定为 {@link OffsetDateTime}。
 */
final class ContextTimes {

    private ContextTimes() {
    }

    static OffsetDateTime of(Instant instant) {
        return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
