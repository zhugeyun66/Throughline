import { useCallback, useEffect, useRef, useState } from 'react';
import { ThroughlineApi, describeError } from '../api/client';
import { BrowserEventTransport } from '../api/eventTransport';
import type {
  Artifact,
  Clarification,
  Decision,
  Finding,
  WorkflowEvent,
  WorkflowSummary,
} from '../api/types';
import { WorkflowEventSync, type SyncStatus } from '../lib/workflowSync';

export interface WorkflowData {
  summary: WorkflowSummary;
  clarifications: Clarification[];
  decisions: Decision[];
  findings: Finding[];
  prdArtifact: Artifact;
  baselineArtifact: Artifact;
}

export interface WorkflowHookState {
  data: WorkflowData | null;
  events: WorkflowEvent[];
  syncStatus: SyncStatus;
  loading: boolean;
  error: string | null;
  refresh: () => Promise<void>;
}

/**
 * 工作流数据与事件同步：加载概览/产物/评审/决策/澄清，并通过 SSE 实时刷新。
 * 断线重连后 catch-up 事件与重新拉取快照共同保证界面状态一致。
 */
export function useWorkflow(api: ThroughlineApi, workflowId: string | null): WorkflowHookState {
  const [data, setData] = useState<WorkflowData | null>(null);
  const [events, setEvents] = useState<WorkflowEvent[]>([]);
  const [syncStatus, setSyncStatus] = useState<SyncStatus>('connecting');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const requestSeq = useRef(0);

  const refresh = useCallback(async () => {
    if (!workflowId) {
      return;
    }
    const seq = ++requestSeq.current;
    try {
      const [summary, clarifications, decisions, findings, prdArtifact, baselineArtifact] = await Promise.all([
        api.getSummary(workflowId),
        api.getClarifications(workflowId),
        api.getDecisions(workflowId),
        api.getFindings(workflowId, true),
        api.getArtifact(workflowId, 'PRD'),
        api.getArtifact(workflowId, 'REQUIREMENT_BASELINE'),
      ]);
      if (seq !== requestSeq.current) {
        return;
      }
      setData({ summary, clarifications, decisions, findings, prdArtifact, baselineArtifact });
      setError(null);
    } catch (caught) {
      if (seq === requestSeq.current) {
        setError(describeError(caught));
      }
    }
  }, [api, workflowId]);

  useEffect(() => {
    if (!workflowId) {
      setData(null);
      setEvents([]);
      setError(null);
      setLoading(false);
      return;
    }
    let cancelled = false;
    setData(null);
    setEvents([]);
    setError(null);
    setLoading(true);
    setSyncStatus('connecting');

    const transport = new BrowserEventTransport(api);
    const sync = new WorkflowEventSync(workflowId, transport, {
      onEvents: (next) => {
        if (!cancelled) {
          setEvents(next);
          void refresh();
        }
      },
      onStatus: (status) => {
        if (!cancelled) {
          setSyncStatus(status);
          if (status === 'live') {
            void refresh();
          }
        }
      },
    });

    refresh().finally(() => {
      if (!cancelled) {
        setLoading(false);
      }
    });
    sync.start().catch((caught: unknown) => {
      if (!cancelled) {
        setError(describeError(caught));
      }
    });
    return () => {
      cancelled = true;
      sync.stop();
    };
  }, [api, workflowId, refresh]);

  return { data, events, syncStatus, loading, error, refresh };
}
