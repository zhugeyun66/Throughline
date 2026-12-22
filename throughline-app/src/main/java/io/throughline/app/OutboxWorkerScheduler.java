package io.throughline.app;

import io.throughline.persistence.outbox.OutboxWorker;
import io.throughline.persistence.outbox.ProcessOutcome;
import java.lang.management.ManagementFactory;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Outbox Worker 定时轮询：按固定间隔领取并处理可执行任务（仅在存在 AgentTaskExecutor 时装配）。
 *
 * <p>每次轮询循环处理至多 {@code batchSize} 条任务；租约、幂等与失败重试由 {@link OutboxWorker} 保证。
 * 未装配任何角色端口（连接器与演示开关均关闭）时不会创建本调度器，任务保持 PENDING 不产生失败伪状态。
 */
public class OutboxWorkerScheduler {

    private static final Logger LOG = LoggerFactory.getLogger(OutboxWorkerScheduler.class);

    private final OutboxWorker worker;
    private final int batchSize;
    private final String workerId;

    public OutboxWorkerScheduler(OutboxWorker worker, int batchSize) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("batchSize 必须为正数");
        }
        this.worker = worker;
        this.batchSize = batchSize;
        this.workerId = "worker-" + ManagementFactory.getRuntimeMXBean().getName();
    }

    @Scheduled(
            fixedDelayString = "${throughline.worker.poll-interval:PT1S}",
            initialDelayString = "${throughline.worker.initial-delay:PT3S}")
    public void poll() {
        if (!worker.hasHandlers()) {
            return;
        }
        for (int processed = 0; processed < batchSize; processed++) {
            Optional<ProcessOutcome> outcome;
            try {
                outcome = worker.processNext(workerId);
            } catch (RuntimeException e) {
                LOG.warn("Outbox worker poll failed unexpectedly", e);
                return;
            }
            if (outcome.isEmpty()) {
                return;
            }
            if (!outcome.get().success()) {
                LOG.warn("Outbox task failed: event={} attempts={} error={}",
                        outcome.get().eventId(), outcome.get().attempts(), outcome.get().error());
            }
        }
    }

    /** 当前调度器实例的 Worker 标识（便于日志排查与多实例区分）。 */
    public String workerId() {
        return workerId;
    }
}
