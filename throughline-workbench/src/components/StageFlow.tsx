import type { WorkflowSummary } from '../api/types';
import { currentStageIndex, presentStatus, STAGES, STATE_LABELS } from '../lib/workflowStatus';

const COUNTER_LABELS: Record<string, string> = {
  autoRevisionRounds: '自动修订轮次',
  autoConsultations: '自动咨询次数',
  onDemandConsultations: '按需咨询次数',
  draftFixAttempts: '初稿结构返工',
  revisionFixAttempts: '修订结构返工',
  automaticFailureRetries: '自动失败重试',
};

export function StageFlow({ summary }: { summary: WorkflowSummary }) {
  const stageIndex = currentStageIndex(summary.state);
  const presentation = presentStatus(summary);
  return (
    <section className="panel">
      <div className="panel-header">
        <h2>阶段流程</h2>
        <code className="chip">{STATE_LABELS[summary.state]}</code>
      </div>
      <p className="panel-note">{presentation.description}</p>
      <ol className="stage-list">
        {STAGES.map((stage, index) => {
          const state = index < stageIndex ? 'done' : index === stageIndex ? 'active' : 'upcoming';
          const currentState = stage.states.includes(summary.state);
          return (
            <li key={stage.key} className={`stage-item stage-${state}`}>
              <span className="stage-index">{index + 1}</span>
              <div className="stage-text">
                <strong>{stage.label}</strong>
                {currentState ? <span className="stage-current">{STATE_LABELS[summary.state]}</span> : null}
              </div>
            </li>
          );
        })}
      </ol>
      {stageIndex < 0 ? (
        <div className={`stage-terminal terminal-${presentation.kind.toLowerCase()}`}>
          {presentation.kind === 'TECH_FAILED'
            ? `技术失败${summary.failureCode ? `：${summary.failureCode}` : ''}，需重试或人工恢复`
            : '工作流已取消'}
        </div>
      ) : null}
      <dl className="meta-grid">
        <div>
          <dt>模板版本</dt>
          <dd>{summary.templateVersion}</dd>
        </div>
        <div>
          <dt>需求基线</dt>
          <dd>{summary.boundBaselineVersion ?? '未绑定'}</dd>
        </div>
        <div>
          <dt>导出 PRD</dt>
          <dd>{summary.exportedPrdVersion ?? '未导出'}</dd>
        </div>
        <div>
          <dt>工作流版本</dt>
          <dd>{summary.version}</dd>
        </div>
      </dl>
      <div className="counters">
        {Object.entries(COUNTER_LABELS).map(([key, label]) => (
          <div key={key} className="counter">
            <span>{label}</span>
            <strong>{summary.counters[key] ?? 0}</strong>
          </div>
        ))}
      </div>
    </section>
  );
}
