import type { Artifact, ArtifactType } from '../api/types';
import { formatTime, shortSha } from '../lib/format';

export interface ArtifactSelection {
  type: ArtifactType;
  version: string | null;
}

interface ArtifactsPanelProps {
  prd: Artifact;
  baseline: Artifact;
  selection: ArtifactSelection;
  onSelect: (type: ArtifactType, version: string | null) => void;
}

interface RevisionGroupProps {
  title: string;
  type: ArtifactType;
  artifact: Artifact;
  selection: ArtifactSelection;
  onSelect: (type: ArtifactType, version: string | null) => void;
}

function RevisionGroup({ title, type, artifact, selection, onSelect }: RevisionGroupProps) {
  const latest = artifact.revisions[artifact.revisions.length - 1];
  return (
    <div className="revision-group">
      <h3>{title}</h3>
      {artifact.revisions.length === 0 ? (
        <p className="empty-hint">暂无版本</p>
      ) : (
        <ul className="revision-list">
          <li>
            <button
              type="button"
              className={`revision-button ${
                selection.type === type && selection.version === null ? 'selected' : ''
              }`}
              onClick={() => onSelect(type, null)}
            >
              <span className="revision-version">最新 · {latest.version}</span>
              <span className="revision-meta">
                {latest.author} · {shortSha(latest.sha256)} · {formatTime(latest.createdAt)}
              </span>
            </button>
          </li>
          {[...artifact.revisions].reverse().map((revision) => (
            <li key={revision.version}>
              <button
                type="button"
                className={`revision-button ${
                  selection.type === type && selection.version === revision.version ? 'selected' : ''
                }`}
                onClick={() => onSelect(type, revision.version)}
              >
                <span className="revision-version">{revision.version}</span>
                <span className="revision-meta">
                  {revision.author} · {shortSha(revision.sha256)}
                </span>
                {revision.changeReason ? <span className="revision-reason">{revision.changeReason}</span> : null}
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

export function ArtifactsPanel({ prd, baseline, selection, onSelect }: ArtifactsPanelProps) {
  return (
    <section className="panel">
      <div className="panel-header">
        <h2>产物与版本</h2>
      </div>
      <RevisionGroup title="PRD" type="PRD" artifact={prd} selection={selection} onSelect={onSelect} />
      <RevisionGroup
        title="需求基线"
        type="REQUIREMENT_BASELINE"
        artifact={baseline}
        selection={selection}
        onSelect={onSelect}
      />
    </section>
  );
}
