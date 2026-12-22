package io.throughline.agentcontext;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时归档到期上下文；通过 {@code throughline.agent-context.retention.enabled} 控制（默认启用）。
 */
@Component
@ConditionalOnProperty(
        prefix = "throughline.agent-context.retention", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ContextRetentionScheduler {

    private static final Logger LOG = LoggerFactory.getLogger(ContextRetentionScheduler.class);

    private final AgentContextRetentionService retention;

    public ContextRetentionScheduler(AgentContextRetentionService retention) {
        this.retention = retention;
    }

    @Scheduled(
            fixedDelayString = "${throughline.agent-context.retention.interval:PT1H}",
            initialDelayString = "${throughline.agent-context.retention.initial-delay:PT1H}")
    public void archiveDueSessions() {
        int archived = retention.archiveDue(Instant.now());
        if (archived > 0) {
            LOG.info("Archived {} expired agent context session(s)", archived);
        }
    }
}
