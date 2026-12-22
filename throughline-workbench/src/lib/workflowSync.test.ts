import { describe, expect, it, vi } from 'vitest';
import type { WorkflowEvent, WorkflowState } from '../api/types';
import {
  lastSequence,
  mergeEvents,
  WorkflowEventSync,
  type EventConnection,
  type EventStreamHandlers,
  type EventTransport,
  type SyncStatus,
} from './workflowSync';

function event(sequence: number, toState: WorkflowState = 'PRD_DRAFTING'): WorkflowEvent {
  return {
    sequence,
    type: 'STATE_TRANSITIONED',
    fromState: null,
    toState,
    command: 'SUBMIT_PRD_DRAFT',
    actor: 'SYSTEM',
    idempotencyKey: `key-${sequence}`,
    reason: null,
    manualOverrideCode: null,
    versionAfter: sequence,
    occurredAt: `2026-12-22T00:00:0${sequence}Z`,
  };
}

class FakeTransport implements EventTransport {
  serverEvents: WorkflowEvent[] = [];
  handlers: EventStreamHandlers | null = null;
  openedAfter: number[] = [];
  closed = false;
  fetchCalls: number[] = [];

  async fetchEvents(_workflowId: string, afterSequence: number): Promise<WorkflowEvent[]> {
    this.fetchCalls.push(afterSequence);
    return this.serverEvents.filter((item) => item.sequence > afterSequence);
  }

  openStream(_workflowId: string, afterSequence: number, handlers: EventStreamHandlers): EventConnection {
    this.openedAfter.push(afterSequence);
    this.handlers = handlers;
    return { close: () => { this.closed = true; } };
  }

  emit(eventValue: WorkflowEvent): void {
    this.handlers?.onEvent(eventValue);
  }
}

describe('mergeEvents', () => {
  it('deduplicates by sequence and keeps ascending order regardless of arrival order', () => {
    const merged = mergeEvents([event(1), event(3)], [event(3), event(2), event(1), event(4)]);
    expect(merged.map((item) => item.sequence)).toEqual([1, 2, 3, 4]);
    expect(lastSequence(merged)).toBe(4);
    expect(lastSequence([])).toBe(0);
  });
});

describe('WorkflowEventSync', () => {
  it('backfills history on start, then dedupes duplicate live deliveries', async () => {
    const transport = new FakeTransport();
    transport.serverEvents = [event(1), event(2)];
    const seen: number[][] = [];
    const statuses: SyncStatus[] = [];
    const sync = new WorkflowEventSync('wf-1', transport, {
      onEvents: (events) => seen.push(events.map((item) => item.sequence)),
      onStatus: (status) => statuses.push(status),
    });

    await sync.start();
    expect(sync.getEvents().map((item) => item.sequence)).toEqual([1, 2]);
    expect(transport.openedAfter).toEqual([2]);
    expect(sync.getStatus()).toBe('connecting');

    transport.handlers?.onOpen();
    expect(sync.getStatus()).toBe('live');
    expect(transport.fetchCalls).toEqual([0, 2]);

    transport.emit(event(2));
    transport.emit(event(3));
    transport.emit(event(3));
    expect(sync.getEvents().map((item) => item.sequence)).toEqual([1, 2, 3]);
    expect(seen[seen.length - 1]).toEqual([1, 2, 3]);
    expect(statuses).toEqual(['live']);

    sync.stop();
    expect(transport.closed).toBe(true);
  });

  it('catches up missed events on reconnect and stays consistent with replayed frames', async () => {
    const transport = new FakeTransport();
    transport.serverEvents = [event(1)];
    const statuses: SyncStatus[] = [];
    const sync = new WorkflowEventSync('wf-1', transport, {
      onStatus: (status) => statuses.push(status),
    });
    await sync.start();
    transport.handlers?.onOpen();

    // 断线期间服务端产生了 2、3
    transport.handlers?.onError();
    expect(sync.getStatus()).toBe('reconnecting');
    transport.serverEvents.push(event(2), event(3));
    // 重连成功：先补取遗漏事件，随后 SSE 又重放了 2、3 与乱序的 4
    transport.handlers?.onOpen();
    await vi.waitFor(() => expect(sync.getEvents()).toHaveLength(3));
    transport.emit(event(2));
    transport.emit(event(3));
    transport.emit(event(4));
    transport.emit(event(3));

    expect(sync.getEvents().map((item) => item.sequence)).toEqual([1, 2, 3, 4]);
    expect(statuses).toEqual(['live', 'reconnecting', 'live']);

    // 再次重连时补取起点已经是 4，不会重复拉取旧事件
    transport.handlers?.onOpen();
    await vi.waitFor(() => expect(transport.fetchCalls.at(-1)).toBe(4));
    sync.stop();
  });

  it('keeps existing events when catch-up fails and retries on next open', async () => {
    const transport = new FakeTransport();
    transport.serverEvents = [event(1)];
    const sync = new WorkflowEventSync('wf-1', transport);
    await sync.start();
    vi.spyOn(transport, 'fetchEvents').mockRejectedValueOnce(new Error('offline'));
    await sync.catchUp();
    expect(sync.getEvents().map((item) => item.sequence)).toEqual([1]);

    transport.serverEvents.push(event(2));
    await sync.catchUp();
    expect(sync.getEvents().map((item) => item.sequence)).toEqual([1, 2]);
    sync.stop();
  });

  it('ignores events and opens after stop and handles first connection failure', async () => {
    const transport = new FakeTransport();
    const sync = new WorkflowEventSync('wf-1', transport);
    transport.fetchEvents = vi.fn().mockRejectedValueOnce(new Error('offline'));
    await expect(sync.start()).rejects.toThrow('offline');

    transport.fetchEvents = async (_id, after) => transport.serverEvents.filter((item) => item.sequence > after);
    transport.serverEvents = [event(1)];
    await sync.start();
    expect(sync.getEvents()).toHaveLength(1);
    sync.stop();
    transport.emit(event(2));
    transport.handlers?.onOpen();
    transport.handlers?.onError();
    expect(sync.getEvents().map((item) => item.sequence)).toEqual([1]);
    expect(sync.getStatus()).toBe('connecting');
  });
});
