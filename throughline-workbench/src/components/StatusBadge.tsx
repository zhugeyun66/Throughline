import type { WorkflowSummary } from '../api/types';
import { presentStatus } from '../lib/workflowStatus';

export function StatusBadge({ summary }: { summary: WorkflowSummary }) {
  const presentation = presentStatus(summary);
  return (
    <div className={`status-badge status-${presentation.kind.toLowerCase()}`} data-status-kind={presentation.kind}>
      <span className="status-dot" aria-hidden="true" />
      <div>
        <div className="status-label">{presentation.label}</div>
        <div className="status-meta">
          <code>{summary.state}</code>
          {summary.failureCode ? <span className="failure-code">{summary.failureCode}</span> : null}
        </div>
      </div>
    </div>
  );
}
