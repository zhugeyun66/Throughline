import { useEffect, useState } from 'react';
import type { ActorIdentity, ActorRole } from '../api/types';
import { ACTOR_ROLE_LABELS } from '../lib/workflowStatus';

interface WorkflowLauncherProps {
  identity: ActorIdentity;
  onIdentityChange: (identity: ActorIdentity) => void;
  currentWorkflowId: string | null;
  busy: boolean;
  onOpen: (workflowId: string) => void;
  onLeave: () => void;
  onCreate: (templateVersion: string, rawRequirement: string) => Promise<boolean>;
  wide?: boolean;
}

const ROLES: ActorRole[] = ['PRODUCT_DECISION_MAKER', 'PROJECT_MEMBER', 'TEMPLATE_ADMIN'];

export function WorkflowLauncher({
  identity,
  onIdentityChange,
  currentWorkflowId,
  busy,
  onOpen,
  onLeave,
  onCreate,
  wide = false,
}: WorkflowLauncherProps) {
  const [workflowInput, setWorkflowInput] = useState(currentWorkflowId ?? '');
  const [showCreate, setShowCreate] = useState(currentWorkflowId === null);
  const [templateVersion, setTemplateVersion] = useState('TPL-v1.0');
  const [rawRequirement, setRawRequirement] = useState('');
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    setWorkflowInput(currentWorkflowId ?? '');
    if (currentWorkflowId) {
      setShowCreate(false);
    }
  }, [currentWorkflowId]);

  const open = () => {
    const trimmed = workflowInput.trim();
    if (!trimmed) {
      setFormError('请输入工作流 ID');
      return;
    }
    setFormError(null);
    onOpen(trimmed);
  };

  const create = async () => {
    if (!identity.projectId.trim() || !identity.actorId.trim()) {
      setFormError('请先填写项目 ID 与操作人身份');
      return;
    }
    if (!templateVersion.trim() || !rawRequirement.trim()) {
      setFormError('请填写模板版本与原始需求');
      return;
    }
    setFormError(null);
    const ok = await onCreate(templateVersion.trim(), rawRequirement.trim());
    if (ok) {
      setRawRequirement('');
      setShowCreate(false);
    }
  };

  return (
    <section className={`panel launcher ${wide ? 'launcher-wide' : ''}`}>
      <div className="panel-header">
        <h2>工作流入口</h2>
        {currentWorkflowId ? (
          <button type="button" className="link-button" onClick={onLeave}>
            离开当前工作流
          </button>
        ) : null}
      </div>

      <label className="field">
        <span>工作流 ID</span>
        <div className="input-row">
          <input
            className="input"
            value={workflowInput}
            placeholder="粘贴工作流 UUID"
            onChange={(event) => setWorkflowInput(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'Enter') {
                open();
              }
            }}
          />
          <button type="button" className="button secondary" disabled={busy} onClick={open}>
            打开
          </button>
        </div>
      </label>

      <div className="launcher-divider" />

      <div className="identity-grid">
        <label className="field">
          <span>项目 ID</span>
          <input
            className="input"
            value={identity.projectId}
            onChange={(event) => onIdentityChange({ ...identity, projectId: event.target.value })}
          />
        </label>
        <label className="field">
          <span>操作人</span>
          <input
            className="input"
            value={identity.actorId}
            onChange={(event) => onIdentityChange({ ...identity, actorId: event.target.value })}
          />
        </label>
        <label className="field">
          <span>角色</span>
          <select
            className="input"
            value={identity.role}
            onChange={(event) => onIdentityChange({ ...identity, role: event.target.value as ActorRole })}
          >
            {ROLES.map((role) => (
              <option key={role} value={role}>
                {ACTOR_ROLE_LABELS[role]}
              </option>
            ))}
          </select>
        </label>
      </div>
      <p className="form-hint">身份来自请求头 X-Actor-Id / X-Actor-Role，项目成员关系由后端配置决定。</p>

      <div className="launcher-divider" />

      {showCreate ? (
        <div className="create-form">
          <label className="field">
            <span>原始需求</span>
            <textarea
              className="textarea"
              rows={wide ? 5 : 3}
              placeholder="描述业务背景、用户与期望结果…"
              value={rawRequirement}
              disabled={busy}
              onChange={(event) => setRawRequirement(event.target.value)}
            />
          </label>
          <label className="field">
            <span>模板版本</span>
            <input
              className="input"
              value={templateVersion}
              disabled={busy}
              onChange={(event) => setTemplateVersion(event.target.value)}
            />
          </label>
          {formError ? <p className="inline-error">{formError}</p> : null}
          <div className="button-row">
            <button type="button" className="button primary" disabled={busy} onClick={() => void create()}>
              创建工作流
            </button>
            {currentWorkflowId ? (
              <button type="button" className="button ghost" onClick={() => setShowCreate(false)}>
                收起
              </button>
            ) : null}
          </div>
        </div>
      ) : (
        <div>
          <button type="button" className="button secondary" onClick={() => setShowCreate(true)}>
            + 新建工作流
          </button>
          {formError ? <p className="inline-error">{formError}</p> : null}
        </div>
      )}
    </section>
  );
}
