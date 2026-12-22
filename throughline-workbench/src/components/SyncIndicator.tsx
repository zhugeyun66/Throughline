import type { SyncStatus } from '../lib/workflowSync';

const LABELS: Record<SyncStatus, string> = {
  connecting: '连接事件流中…',
  live: '实时同步中',
  reconnecting: '连接中断，重连并补取事件中…',
};

export function SyncIndicator({ status }: { status: SyncStatus }) {
  return (
    <span className={`sync-indicator sync-${status}`} title="SSE 事件流；断线重连后按事件序号补取并去重">
      <span className="sync-dot" aria-hidden="true" />
      {LABELS[status]}
    </span>
  );
}
