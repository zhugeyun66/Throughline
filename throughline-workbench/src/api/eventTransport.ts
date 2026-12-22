import type { ThroughlineApi } from '../api/client';
import type { WorkflowEvent } from '../api/types';
import type { EventConnection, EventStreamHandlers, EventTransport } from '../lib/workflowSync';

/** 浏览器 EventSource 实现：断线由浏览器自动重连，重连后触发 onOpen 供同步器补取事件。 */
export class BrowserEventTransport implements EventTransport {
  private readonly api: ThroughlineApi;

  constructor(api: ThroughlineApi) {
    this.api = api;
  }

  fetchEvents(workflowId: string, afterSequence: number): Promise<WorkflowEvent[]> {
    return this.api.getEvents(workflowId, afterSequence);
  }

  openStream(workflowId: string, afterSequence: number, handlers: EventStreamHandlers): EventConnection {
    const source = new EventSource(this.api.streamUrl(workflowId, afterSequence));
    source.onopen = () => handlers.onOpen();
    source.onerror = () => handlers.onError();
    source.addEventListener('workflow-event', (message) => {
      try {
        const event = JSON.parse((message as MessageEvent<string>).data) as WorkflowEvent;
        if (typeof event?.sequence === 'number') {
          handlers.onEvent(event);
        }
      } catch {
        // 单帧损坏不阻塞后续事件；遗漏由重连补取兜底。
      }
    });
    return {
      close: () => source.close(),
    };
  }
}
