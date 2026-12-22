import type { WorkflowEvent } from '../api/types';

/** 事件合并：按序号去重并升序排列；重复投递或乱序到达都不影响最终状态。 */
export function mergeEvents(existing: readonly WorkflowEvent[], incoming: readonly WorkflowEvent[]): WorkflowEvent[] {
  const bySequence = new Map<number, WorkflowEvent>();
  for (const event of existing) {
    bySequence.set(event.sequence, event);
  }
  for (const event of incoming) {
    bySequence.set(event.sequence, event);
  }
  return [...bySequence.values()].sort((left, right) => left.sequence - right.sequence);
}

/** 已收到的最大事件序号；空列表为 0。 */
export function lastSequence(events: readonly WorkflowEvent[]): number {
  return events.reduce((max, event) => Math.max(max, event.sequence), 0);
}

/** SSE 事件源抽象：便于在测试中模拟断线重连。 */
export interface EventConnection {
  close(): void;
}

export interface EventStreamHandlers {
  onEvent(event: WorkflowEvent): void;
  onOpen(): void;
  onError(): void;
}

export interface EventTransport {
  fetchEvents(workflowId: string, afterSequence: number): Promise<WorkflowEvent[]>;
  openStream(workflowId: string, afterSequence: number, handlers: EventStreamHandlers): EventConnection;
}

export type SyncStatus = 'connecting' | 'live' | 'reconnecting';

export interface WorkflowEventSyncOptions {
  onEvents?: (events: WorkflowEvent[]) => void;
  onStatus?: (status: SyncStatus) => void;
}

/**
 * 工作流事件同步器（技术方案 §14.2）。
 *
 * <p>启动时先按序号补取历史事件，再打开 SSE；每次连接建立（含断线重连）都按
 * {@code afterSequence=lastSequence} 补取遗漏事件；所有来源的事件按序号去重合并，
 * 因此重复投递、乱序推送与断线重连后状态仍保持一致。
 */
export class WorkflowEventSync {
  private events: WorkflowEvent[] = [];
  private connection: EventConnection | null = null;
  private status: SyncStatus = 'connecting';
  private stopped = false;
  private readonly workflowId: string;
  private readonly transport: EventTransport;
  private readonly onEvents?: (events: WorkflowEvent[]) => void;
  private readonly onStatus?: (status: SyncStatus) => void;

  constructor(workflowId: string, transport: EventTransport, options: WorkflowEventSyncOptions = {}) {
    this.workflowId = workflowId;
    this.transport = transport;
    this.onEvents = options.onEvents;
    this.onStatus = options.onStatus;
  }

  getEvents(): WorkflowEvent[] {
    return this.events;
  }

  getStatus(): SyncStatus {
    return this.status;
  }

  async start(): Promise<void> {
    this.stopped = false;
    this.setStatus('connecting');
    const initial = await this.transport.fetchEvents(this.workflowId, 0);
    if (this.stopped) {
      return;
    }
    this.applyEvents(initial);
    this.connection = this.transport.openStream(this.workflowId, lastSequence(this.events), {
      onEvent: (event) => {
        if (!this.stopped) {
          this.applyEvents([event]);
        }
      },
      onOpen: () => {
        if (this.stopped) {
          return;
        }
        this.setStatus('live');
        void this.catchUp();
      },
      onError: () => {
        if (!this.stopped) {
          this.setStatus('reconnecting');
        }
      },
    });
  }

  stop(): void {
    this.stopped = true;
    this.connection?.close();
    this.connection = null;
  }

  /** 断线重连后按最后序号补取遗漏事件；失败时保持现有数据，等待下次连接事件重试。 */
  async catchUp(): Promise<void> {
    try {
      const missed = await this.transport.fetchEvents(this.workflowId, lastSequence(this.events));
      if (!this.stopped && missed.length > 0) {
        this.applyEvents(missed);
      }
    } catch {
      // 补取失败不破坏已有事件；下一次 onOpen 会再次补取。
    }
  }

  private applyEvents(incoming: WorkflowEvent[]): void {
    const merged = mergeEvents(this.events, incoming);
    const changed = merged.length !== this.events.length
      || merged.some((event, index) => event.sequence !== this.events[index]?.sequence);
    this.events = merged;
    if (changed) {
      this.onEvents?.(this.events);
    }
  }

  private setStatus(status: SyncStatus): void {
    if (this.status === status) {
      return;
    }
    this.status = status;
    this.onStatus?.(status);
  }
}
