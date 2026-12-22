import { useEffect, useState } from 'react';
import type { Clarification, WorkflowEvent } from '../api/types';
import { formatTime } from '../lib/format';
import { STATE_LABELS } from '../lib/workflowStatus';
import type { SyncStatus } from '../lib/workflowSync';
import { SyncIndicator } from './SyncIndicator';

interface ConversationPanelProps {
  clarifications: Clarification[];
  events: WorkflowEvent[];
  syncStatus: SyncStatus;
  busy: boolean;
  onAnswer: (answers: Record<string, string>) => Promise<boolean>;
}

export function ConversationPanel({
  clarifications,
  events,
  syncStatus,
  busy,
  onAnswer,
}: ConversationPanelProps) {
  const [answers, setAnswers] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);

  const unanswered = clarifications.filter((item) => !item.answered);
  const answered = clarifications.filter((item) => item.answered);
  const unansweredKey = unanswered.map((item) => item.exchangeId).join(',');

  useEffect(() => {
    setAnswers({});
    setFormError(null);
  }, [unansweredKey]);

  const submit = async () => {
    const payload: Record<string, string> = {};
    for (const [exchangeId, value] of Object.entries(answers)) {
      if (value.trim()) {
        payload[exchangeId] = value.trim();
      }
    }
    if (Object.keys(payload).length === 0) {
      setFormError('请至少回答一个问题（可点击选项快速填入，或填写自定义回答）');
      return;
    }
    setFormError(null);
    const ok = await onAnswer(payload);
    if (ok) {
      setAnswers({});
    }
  };

  return (
    <div className="conversation-panel">
      {unanswered.length > 0 ? (
        <section className="subpanel clarification-request">
          <div className="subpanel-header">
            <h3>待回答的澄清问题</h3>
            <span className="count-pill">{unanswered.length}</span>
          </div>
          {unanswered.map((item) => (
            <div key={item.exchangeId} className="question-card">
              <div className="question-head">
                <span className="chip">{item.questionId}</span>
                <strong>{item.question}</strong>
              </div>
              <div className="question-meta">
                {item.reason ? <p>提问原因：{item.reason}</p> : null}
                {item.impact ? <p>不回答的影响：{item.impact}</p> : null}
                {item.recommendation ? <p>推荐项：{item.recommendation}</p> : null}
              </div>
              {item.options.length > 0 ? (
                <div className="option-list">
                  {item.options.map((option) => (
                    <button
                      key={option}
                      type="button"
                      className={`option-chip ${answers[item.exchangeId] === option ? 'selected' : ''}`}
                      disabled={busy}
                      onClick={() => setAnswers((current) => ({ ...current, [item.exchangeId]: option }))}
                    >
                      {option}
                    </button>
                  ))}
                  {item.allowsUndecided ? (
                    <button
                      type="button"
                      className={`option-chip ${answers[item.exchangeId] === '暂不确定' ? 'selected' : ''}`}
                      disabled={busy}
                      onClick={() => setAnswers((current) => ({ ...current, [item.exchangeId]: '暂不确定' }))}
                    >
                      暂不确定
                    </button>
                  ) : null}
                </div>
              ) : null}
              <textarea
                className="textarea"
                rows={2}
                placeholder="填写或修改你的回答…"
                value={answers[item.exchangeId] ?? ''}
                disabled={busy}
                onChange={(event) =>
                  setAnswers((current) => ({ ...current, [item.exchangeId]: event.target.value }))
                }
              />
            </div>
          ))}
          {formError ? <p className="inline-error">{formError}</p> : null}
          <div className="form-actions">
            <button type="button" className="button primary" disabled={busy} onClick={() => void submit()}>
              提交回答
            </button>
            <span className="form-hint">提交后工作流回到需求澄清，并由需求分析师继续分析。</span>
          </div>
        </section>
      ) : null}

      <section className="subpanel">
        <div className="subpanel-header">
          <h3>需求澄清记录</h3>
          <span className="muted">共 {clarifications.length} 轮问答</span>
        </div>
        {clarifications.length === 0 ? (
          <p className="empty-hint">还没有澄清问答。</p>
        ) : (
          <ul className="qa-list">
            {[...answered, ...unanswered].map((item) => (
              <li key={item.exchangeId} className="qa-item">
                <div className="qa-question">
                  <span className="chip">{item.questionId}</span>
                  <span>{item.question}</span>
                </div>
                <div className={`qa-answer ${item.answered ? 'answered' : 'pending'}`}>
                  {item.answered
                    ? `回答：${item.answer}（${item.answeredBy ?? '未知'} · ${formatTime(item.answeredAt)}）`
                    : '尚未回答'}
                </div>
              </li>
            ))}
          </ul>
        )}
      </section>

      <section className="subpanel">
        <div className="subpanel-header">
          <h3>工作流动态</h3>
          <SyncIndicator status={syncStatus} />
        </div>
        {events.length === 0 ? (
          <p className="empty-hint">暂无事件。</p>
        ) : (
          <ol className="event-list">
            {[...events].reverse().map((event) => (
              <li key={event.sequence} className="event-item">
                <div className="event-line">
                  <span className="event-seq">#{event.sequence}</span>
                  <span className="event-time">{formatTime(event.occurredAt)}</span>
                  <span className="event-actor">{event.actor}</span>
                </div>
                <div className="event-body">
                  <span className="event-state">{STATE_LABELS[event.toState] ?? event.toState}</span>
                  {event.fromState ? (
                    <span className="event-from">来自 {STATE_LABELS[event.fromState] ?? event.fromState}</span>
                  ) : (
                    <span className="event-from">创建工作流</span>
                  )}
                  {event.command ? <code className="event-command">{event.command}</code> : null}
                </div>
                {event.reason ? <div className="event-reason">原因：{event.reason}</div> : null}
                {event.manualOverrideCode ? (
                  <div className="event-reason">人工越过：{event.manualOverrideCode}</div>
                ) : null}
              </li>
            ))}
          </ol>
        )}
      </section>
    </div>
  );
}
