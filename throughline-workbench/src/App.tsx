import { useCallback, useEffect, useMemo, useState } from 'react';
import { ApiError, ThroughlineApi, describeError } from './api/client';
import type { ActorIdentity, Finding } from './api/types';
import { ArtifactsPanel, type ArtifactSelection } from './components/ArtifactsPanel';
import { ConversationPanel } from './components/ConversationPanel';
import { DecisionInbox } from './components/DecisionInbox';
import { MarkdownView } from './components/MarkdownView';
import { StageFlow } from './components/StageFlow';
import { StatusBadge } from './components/StatusBadge';
import { SyncIndicator } from './components/SyncIndicator';
import { WorkflowLauncher } from './components/WorkflowLauncher';
import { useWorkflow } from './hooks/useWorkflow';
import { formatTime, newIdempotencyKey, shortSha } from './lib/format';

const IDENTITY_KEY = 'throughline.identity';
const WORKFLOW_KEY = 'throughline.workflowId';
const DEFAULT_IDENTITY: ActorIdentity = {
  actorId: 'owner-1',
  role: 'PRODUCT_DECISION_MAKER',
  projectId: 'project-1',
};

type MiddleTab = 'conversation' | 'artifact' | 'findings';

function loadIdentity(): ActorIdentity {
  try {
    const raw = window.localStorage.getItem(IDENTITY_KEY);
    if (!raw) {
      return DEFAULT_IDENTITY;
    }
    const parsed = JSON.parse(raw) as Partial<ActorIdentity>;
    if (typeof parsed.actorId === 'string' && typeof parsed.projectId === 'string' && typeof parsed.role === 'string') {
      return { actorId: parsed.actorId, projectId: parsed.projectId, role: parsed.role };
    }
  } catch {
    // 忽略损坏的本地配置，使用默认身份。
  }
  return DEFAULT_IDENTITY;
}

function loadWorkflowId(): string | null {
  try {
    return window.localStorage.getItem(WORKFLOW_KEY);
  } catch {
    return null;
  }
}

function groupFindings(findings: Finding[]): Array<[string, Finding[]]> {
  const groups = new Map<string, Finding[]>();
  for (const finding of findings) {
    const list = groups.get(finding.prdVersion) ?? [];
    list.push(finding);
    groups.set(finding.prdVersion, list);
  }
  return [...groups.entries()];
}

export default function App() {
  const api = useMemo(() => new ThroughlineApi(), []);
  const [identity, setIdentity] = useState<ActorIdentity>(loadIdentity);
  const [workflowId, setWorkflowId] = useState<string | null>(loadWorkflowId);
  const [busy, setBusy] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  const [middleTab, setMiddleTab] = useState<MiddleTab>('conversation');
  const [selection, setSelection] = useState<ArtifactSelection>({ type: 'PRD', version: null });
  const [versionedContent, setVersionedContent] = useState<string | null>(null);
  const [versionedLoading, setVersionedLoading] = useState(false);

  const { data, events, syncStatus, loading, error, refresh } = useWorkflow(api, workflowId);

  useEffect(() => {
    try {
      window.localStorage.setItem(IDENTITY_KEY, JSON.stringify(identity));
    } catch {
      // 本地存储不可用时忽略（隐私模式等）。
    }
  }, [identity]);

  useEffect(() => {
    try {
      if (workflowId) {
        window.localStorage.setItem(WORKFLOW_KEY, workflowId);
      } else {
        window.localStorage.removeItem(WORKFLOW_KEY);
      }
    } catch {
      // 忽略本地存储异常。
    }
    setSelection({ type: 'PRD', version: null });
    setVersionedContent(null);
    setActionError(null);
    setMiddleTab('conversation');
  }, [workflowId]);

  useEffect(() => {
    if (!workflowId || selection.version === null) {
      setVersionedContent(null);
      setVersionedLoading(false);
      return;
    }
    let cancelled = false;
    setVersionedLoading(true);
    api.getArtifact(workflowId, selection.type, selection.version)
      .then((artifact) => {
        if (!cancelled) {
          setVersionedContent(artifact.latestContent);
        }
      })
      .catch((caught: unknown) => {
        if (!cancelled) {
          setActionError(describeError(caught));
        }
      })
      .finally(() => {
        if (!cancelled) {
          setVersionedLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [api, workflowId, selection]);

  const runAction = useCallback(async (action: () => Promise<unknown>): Promise<boolean> => {
    setBusy(true);
    setActionError(null);
    try {
      await action();
      await refresh();
      return true;
    } catch (caught) {
      setActionError(describeError(caught));
      if (caught instanceof ApiError && caught.status === 409) {
        void refresh();
      }
      return false;
    } finally {
      setBusy(false);
    }
  }, [refresh]);

  const handleCreate = async (templateVersion: string, rawRequirement: string): Promise<boolean> => {
    setBusy(true);
    setActionError(null);
    try {
      const created = await api.createWorkflow(
        identity.projectId.trim(),
        templateVersion,
        rawRequirement,
        identity,
        newIdempotencyKey(),
      );
      setWorkflowId(created.workflowId);
      return true;
    } catch (caught) {
      setActionError(describeError(caught));
      return false;
    } finally {
      setBusy(false);
    }
  };

  const summary = data?.summary ?? null;

  const handleAnswer = async (answers: Record<string, string>): Promise<boolean> => {
    if (!workflowId || !summary) {
      return false;
    }
    return runAction(() =>
      api.answerClarifications(workflowId, answers, identity, summary.version, newIdempotencyKey()),
    );
  };

  const handleRequestBaselineRevision = () => {
    if (!workflowId || !summary) {
      return;
    }
    void runAction(() =>
      api.requestBaselineRevision(workflowId, identity, summary.version, newIdempotencyKey()),
    );
  };

  const handleConfirmBaseline = () => {
    if (!workflowId || !summary) {
      return;
    }
    void runAction(() => api.confirmBaseline(workflowId, identity, summary.version, newIdempotencyKey()));
  };

  const handleDecide = (decisionId: string, approve: boolean) => {
    if (!workflowId || !summary) {
      return;
    }
    void runAction(() =>
      api.decide(workflowId, decisionId, approve, identity, summary.version, newIdempotencyKey()),
    );
  };

  const handleExport = () => {
    if (!workflowId || !summary) {
      return;
    }
    void runAction(() => api.exportPrd(workflowId, identity, summary.version, newIdempotencyKey()));
  };

  const handleRequestConsultation = async (topic: string, question: string): Promise<boolean> => {
    if (!workflowId || !summary) {
      return false;
    }
    return runAction(() =>
      api.requestConsultation(workflowId, topic, question, identity, summary.version, newIdempotencyKey()),
    );
  };

  const artifactList = data ? (selection.type === 'PRD' ? data.prdArtifact : data.baselineArtifact) : null;
  const selectedRevision = artifactList
    ? selection.version
      ? artifactList.revisions.find((revision) => revision.version === selection.version) ?? null
      : artifactList.revisions[artifactList.revisions.length - 1] ?? null
    : null;
  const artifactContent = selection.version === null ? artifactList?.latestContent ?? null : versionedContent;
  const findingGroups = data ? groupFindings(data.findings) : [];

  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="brand">
          <span className="brand-mark">TL</span>
          <div>
            <h1>Throughline 主线</h1>
            <p>多 Agent 需求 → PRD 三栏协作工作台</p>
          </div>
        </div>
        {workflowId ? (
          <div className="topbar-status">
            {summary ? <StatusBadge summary={summary} /> : null}
            <SyncIndicator status={syncStatus} />
          </div>
        ) : null}
      </header>

      {actionError ? (
        <div className="alert error global-alert" role="alert">
          <span>{actionError}</span>
          <button type="button" className="link-button" onClick={() => setActionError(null)}>
            关闭
          </button>
        </div>
      ) : null}

      {!workflowId ? (
        <main className="onboarding">
          <WorkflowLauncher
            identity={identity}
            onIdentityChange={setIdentity}
            currentWorkflowId={null}
            busy={busy}
            onOpen={setWorkflowId}
            onLeave={() => setWorkflowId(null)}
            onCreate={handleCreate}
            wide
          />
          <section className="panel guide-panel">
            <h2>从这里开始</h2>
            <ol className="guide-list">
              <li>
                <strong>配置身份</strong>：后端默认拒绝未配置的成员；启动时通过
                <code>throughline.security.members</code> 配置项目成员与角色。
              </li>
              <li>
                <strong>提交原始需求</strong>：创建工作流后，需求分析师 Agent 会自动开始澄清并推进阶段。
              </li>
              <li>
                <strong>处理决策收件箱</strong>：回答澄清问题、确认冻结需求基线、批准专家建议与风险接受。
              </li>
              <li>
                <strong>验收并导出</strong>：验收条件满足后导出干净的 PRD Markdown，评审摘要单独下载。
              </li>
            </ol>
            <p className="panel-note">
              界面明确区分“自动处理中 / 等待用户 / 技术失败”三种状态；事件流断线重连后会按序号补取并去重。
            </p>
          </section>
        </main>
      ) : (
        <main className="workbench-grid">
          <aside className="column column-left">
            <WorkflowLauncher
              identity={identity}
              onIdentityChange={setIdentity}
              currentWorkflowId={workflowId}
              busy={busy}
              onOpen={setWorkflowId}
              onLeave={() => setWorkflowId(null)}
              onCreate={handleCreate}
            />
            {summary ? (
              <>
                <StageFlow summary={summary} />
                <ArtifactsPanel
                  prd={data!.prdArtifact}
                  baseline={data!.baselineArtifact}
                  selection={selection}
                  onSelect={(type, version) => {
                    setSelection({ type, version });
                    setMiddleTab('artifact');
                  }}
                />
              </>
            ) : null}
          </aside>

          <section className="column column-middle">
            {!data ? (
              <div className="panel state-panel">
                {error ? (
                  <>
                    <h2>无法加载工作流</h2>
                    <p className="inline-error">{error}</p>
                    <div className="button-row">
                      <button type="button" className="button secondary" onClick={() => setWorkflowId(null)}>
                        返回工作流入口
                      </button>
                    </div>
                  </>
                ) : (
                  <p>{loading ? '正在加载工作流…' : '请输入或新建工作流'}</p>
                )}
              </div>
            ) : (
              <>
                <nav className="tabs" aria-label="中栏视图">
                  <button
                    type="button"
                    className={`tab ${middleTab === 'conversation' ? 'active' : ''}`}
                    onClick={() => setMiddleTab('conversation')}
                  >
                    对话与动态
                  </button>
                  <button
                    type="button"
                    className={`tab ${middleTab === 'artifact' ? 'active' : ''}`}
                    onClick={() => setMiddleTab('artifact')}
                  >
                    产物预览
                  </button>
                  <button
                    type="button"
                    className={`tab ${middleTab === 'findings' ? 'active' : ''}`}
                    onClick={() => setMiddleTab('findings')}
                  >
                    评审对照
                    {data.findings.length > 0 ? <span className="tab-count">{data.findings.length}</span> : null}
                  </button>
                </nav>

                {middleTab === 'conversation' ? (
                  <ConversationPanel
                    clarifications={data.clarifications}
                    events={events}
                    syncStatus={syncStatus}
                    busy={busy}
                    onAnswer={handleAnswer}
                  />
                ) : null}

                {middleTab === 'artifact' ? (
                  <section className="panel artifact-preview">
                    <div className="artifact-meta">
                      <div>
                        <h2>{selection.type === 'PRD' ? 'PRD 预览' : '需求基线预览'}</h2>
                        <p className="muted">
                          {selectedRevision
                            ? `${selectedRevision.version} · ${selectedRevision.author} · ${formatTime(selectedRevision.createdAt)}`
                            : '暂无修订'}
                        </p>
                      </div>
                      {selectedRevision ? (
                        <div className="artifact-tags">
                          <code title={selectedRevision.sha256}>sha256 {shortSha(selectedRevision.sha256)}</code>
                          {selectedRevision.inputVersions.template ? (
                            <code>模板 {selectedRevision.inputVersions.template}</code>
                          ) : null}
                          {selectedRevision.inputVersions.requirementBaseline ? (
                            <code>需求 {selectedRevision.inputVersions.requirementBaseline}</code>
                          ) : null}
                        </div>
                      ) : null}
                    </div>
                    {selection.version !== null && versionedLoading ? (
                      <p className="empty-hint">正在加载 {selection.version} …</p>
                    ) : (
                      <MarkdownView content={artifactContent} emptyHint="该产物尚无内容" />
                    )}
                  </section>
                ) : null}

                {middleTab === 'findings' ? (
                  <section className="panel">
                    <div className="panel-header">
                      <h2>评审对照</h2>
                      <span className="muted">含已关闭问题，按 PRD 版本归档</span>
                    </div>
                    {findingGroups.length === 0 ? (
                      <p className="empty-hint">尚无评审问题记录。</p>
                    ) : (
                      findingGroups.map(([prdVersion, list]) => (
                        <div key={prdVersion} className="finding-group">
                          <h3>{prdVersion}</h3>
                          {list.map((finding) => (
                            <article
                              key={`${finding.prdVersion}-${finding.findingId}`}
                              className={`finding-card severity-${finding.severity.toLowerCase()}`}
                            >
                              <div className="finding-head">
                                <span className="chip">{finding.findingId}</span>
                                <span className={`badge badge-severity-${finding.severity.toLowerCase()}`}>
                                  {finding.severity}
                                </span>
                                <span className="chip">{finding.type}</span>
                                <span className={`decision-status status-${finding.status.toLowerCase()}`}>
                                  {finding.status}
                                </span>
                              </div>
                              <p className="finding-desc">{finding.description}</p>
                              {finding.prdEvidence ? (
                                <p className="finding-detail">PRD 依据：{finding.prdEvidence}</p>
                              ) : null}
                              {finding.suggestion ? (
                                <p className="finding-detail">修订建议：{finding.suggestion}</p>
                              ) : null}
                              {finding.resolution ? (
                                <p className="finding-detail">处理结论：{finding.resolution}</p>
                              ) : null}
                              {finding.relatedRequirementIds.length > 0 ? (
                                <p className="finding-detail">关联需求：{finding.relatedRequirementIds.join('、')}</p>
                              ) : null}
                            </article>
                          ))}
                        </div>
                      ))
                    )}
                  </section>
                ) : null}
              </>
            )}
          </section>

          <aside className="column column-right">
            {data && summary ? (
              <DecisionInbox
                summary={summary}
                clarifications={data.clarifications}
                decisions={data.decisions}
                identity={identity}
                busy={busy}
                actionError={null}
                prdDownloadUrl={api.prdDownloadUrl(workflowId)}
                reviewSummaryDownloadUrl={api.reviewSummaryDownloadUrl(workflowId)}
                onOpenConversation={() => setMiddleTab('conversation')}
                onRequestBaselineRevision={handleRequestBaselineRevision}
                onConfirmBaseline={handleConfirmBaseline}
                onDecide={handleDecide}
                onExport={handleExport}
                onRequestConsultation={handleRequestConsultation}
              />
            ) : (
              <section className="panel">
                <div className="panel-header">
                  <h2>决策收件箱</h2>
                </div>
                <p className="empty-hint">加载工作流后显示待办决策。</p>
              </section>
            )}
          </aside>
        </main>
      )}
    </div>
  );
}
