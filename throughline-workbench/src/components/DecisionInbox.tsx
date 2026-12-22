import { useState } from 'react';
import type {
  ActorIdentity,
  Clarification,
  Decision,
  WorkflowSummary,
} from '../api/types';
import {
  decisionStatusLabel,
  decisionTypeLabel,
  presentStatus,
} from '../lib/workflowStatus';

interface DecisionInboxProps {
  summary: WorkflowSummary;
  clarifications: Clarification[];
  decisions: Decision[];
  identity: ActorIdentity;
  busy: boolean;
  actionError: string | null;
  prdDownloadUrl: string;
  reviewSummaryDownloadUrl: string;
  onOpenConversation: () => void;
  onRequestBaselineRevision: () => void;
  onConfirmBaseline: () => void;
  onDecide: (decisionId: string, approve: boolean) => void;
  onExport: () => void;
  onRequestConsultation: (topic: string, question: string) => Promise<boolean>;
}

export function DecisionInbox({
  summary,
  clarifications,
  decisions,
  identity,
  busy,
  actionError,
  prdDownloadUrl,
  reviewSummaryDownloadUrl,
  onOpenConversation,
  onRequestBaselineRevision,
  onConfirmBaseline,
  onDecide,
  onExport,
  onRequestConsultation,
}: DecisionInboxProps) {
  const [topic, setTopic] = useState('');
  const [question, setQuestion] = useState('');
  const [consultError, setConsultError] = useState<string | null>(null);
  const pendingClarifications = clarifications.filter((item) => !item.answered);
  const pendingDecisions = decisions.filter((decision) => decision.status === 'PENDING');
  const canDecide = identity.role === 'PRODUCT_DECISION_MAKER';
  const status = presentStatus(summary);
  const decisionHint = canDecide ? '' : '需要切换到“产品决策人”角色才能执行此动作';

  const submitConsultation = async () => {
    if (!topic.trim() || !question.trim()) {
      setConsultError('请填写咨询主题与问题');
      return;
    }
    setConsultError(null);
    const ok = await onRequestConsultation(topic.trim(), question.trim());
    if (ok) {
      setTopic('');
      setQuestion('');
    }
  };

  const hasInboxItems =
    pendingClarifications.length > 0
    || summary.state === 'WAITING_BASELINE_CONFIRM'
    || pendingDecisions.length > 0
    || summary.state === 'ACCEPTANCE_READY'
    || summary.state === 'EXPORTED'
    || summary.state === 'FAILED';

  return (
    <section className="panel inbox-panel">
      <div className="panel-header">
        <h2>决策收件箱</h2>
        <span className={`state-chip state-${status.kind.toLowerCase()}`}>{status.label}</span>
      </div>
      <p className="panel-note">统一展示待回答问题、基线确认、待决定事项、验收导出与技术失败。</p>

      {actionError ? (
        <div className="alert error inline" role="alert">
          {actionError}
        </div>
      ) : null}

      {pendingClarifications.length > 0 ? (
        <div className="inbox-card">
          <div className="inbox-card-head">
            <span className="badge badge-warn">待回答</span>
            <span className="muted">{pendingClarifications.length} 个澄清问题</span>
          </div>
          <ul className="compact-list">
            {pendingClarifications.map((item) => (
              <li key={item.exchangeId}>
                <span className="chip">{item.questionId}</span> {item.question}
              </li>
            ))}
          </ul>
          <button type="button" className="button primary" onClick={onOpenConversation}>
            去中栏对话回答
          </button>
        </div>
      ) : null}

      {summary.state === 'WAITING_BASELINE_CONFIRM' ? (
        <div className="inbox-card">
          <div className="inbox-card-head">
            <span className="badge badge-warn">基线确认</span>
            <span className="muted">冻结后才是 PRD 编写的唯一范围依据</span>
          </div>
          <div className="button-row">
            <button
              type="button"
              className="button primary"
              disabled={busy || !canDecide}
              title={decisionHint}
              onClick={onConfirmBaseline}
            >
              确认冻结需求基线
            </button>
            <button
              type="button"
              className="button secondary"
              disabled={busy}
              onClick={onRequestBaselineRevision}
            >
              要求继续修改
            </button>
          </div>
          {!canDecide ? <p className="form-hint">{decisionHint}</p> : null}
        </div>
      ) : null}

      {pendingDecisions.map((decision) => (
        <div key={decision.decisionId} className="inbox-card">
          <div className="inbox-card-head">
            <span className="badge badge-warn">{decisionTypeLabel(decision.type)}</span>
            <span className="chip">{decision.decisionId}</span>
          </div>
          <p className="inbox-summary">{decision.summary}</p>
          {decision.rationale ? <p className="inbox-rationale">依据：{decision.rationale}</p> : null}
          {decision.relatedRequirementIds.length > 0 ? (
            <p className="inbox-rationale">关联需求：{decision.relatedRequirementIds.join('、')}</p>
          ) : null}
          <div className="button-row">
            <button
              type="button"
              className="button primary"
              disabled={busy || !canDecide}
              title={decisionHint}
              onClick={() => onDecide(decision.decisionId, true)}
            >
              批准
            </button>
            <button
              type="button"
              className="button danger"
              disabled={busy || !canDecide}
              title={decisionHint}
              onClick={() => onDecide(decision.decisionId, false)}
            >
              拒绝
            </button>
          </div>
          {!canDecide ? <p className="form-hint">{decisionHint}</p> : null}
        </div>
      ))}

      {summary.state === 'PRD_DRAFTING' ? (
        <div className="inbox-card">
          <div className="inbox-card-head">
            <span className="badge badge-info">按需专家咨询</span>
          </div>
          <input
            className="input"
            placeholder="咨询主题（如：登录安全规则）"
            value={topic}
            disabled={busy}
            onChange={(event) => setTopic(event.target.value)}
          />
          <textarea
            className="textarea"
            rows={2}
            placeholder="向产品需求专家提出的问题…"
            value={question}
            disabled={busy}
            onChange={(event) => setQuestion(event.target.value)}
          />
          {consultError ? <p className="inline-error">{consultError}</p> : null}
          <button type="button" className="button secondary" disabled={busy} onClick={() => void submitConsultation()}>
            发起咨询
          </button>
        </div>
      ) : null}

      {summary.state === 'ACCEPTANCE_READY' ? (
        <div className="inbox-card accent">
          <div className="inbox-card-head">
            <span className="badge badge-ok">验收就绪</span>
          </div>
          <p className="inbox-summary">验收条件已满足，可以导出干净的 PRD Markdown；评审摘要单独导出。</p>
          <button
            type="button"
            className="button primary"
            disabled={busy || !canDecide}
            title={decisionHint}
            onClick={onExport}
          >
            确认验收并导出
          </button>
          {!canDecide ? <p className="form-hint">{decisionHint}</p> : null}
        </div>
      ) : null}

      {summary.state === 'EXPORTED' ? (
        <div className="inbox-card accent">
          <div className="inbox-card-head">
            <span className="badge badge-ok">已导出</span>
            <span className="chip">{summary.exportedPrdVersion}</span>
          </div>
          <p className="inbox-summary">
            导出文件只包含通过验收的 PRD 正文与可追溯版本信息，不含内部讨论与未批准意见。
          </p>
          <div className="download-list">
            <a className="button primary" href={prdDownloadUrl} target="_blank" rel="noreferrer">
              下载 PRD Markdown
            </a>
            <a className="button secondary" href={reviewSummaryDownloadUrl} target="_blank" rel="noreferrer">
              下载评审摘要
            </a>
          </div>
        </div>
      ) : null}

      {summary.state === 'FAILED' ? (
        <div className="inbox-card danger">
          <div className="inbox-card-head">
            <span className="badge badge-danger">技术失败</span>
            {summary.failureCode ? <code className="chip">{summary.failureCode}</code> : null}
          </div>
          <p className="inbox-summary">工作流已进入技术失败状态，待重试或人工恢复后才能继续。</p>
        </div>
      ) : null}

      {!hasInboxItems && summary.state !== 'PRD_DRAFTING' ? (
        <p className="empty-hint">当前没有等待处理的决策事项。</p>
      ) : null}

      {decisions.some((decision) => decision.status !== 'PENDING') ? (
        <div className="decision-history">
          <h3>历史决策</h3>
          <ul className="compact-list">
            {decisions
              .filter((decision) => decision.status !== 'PENDING')
              .map((decision) => (
                <li key={decision.decisionId}>
                  <span className="chip">{decision.decisionId}</span>
                  <span>{decisionTypeLabel(decision.type)}</span>
                  <span className={`decision-status status-${decision.status.toLowerCase()}`}>
                    {decisionStatusLabel(decision.status)}
                  </span>
                  <span className="muted">{decision.summary}</span>
                </li>
              ))}
          </ul>
        </div>
      ) : null}
    </section>
  );
}
