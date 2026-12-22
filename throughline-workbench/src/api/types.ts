/** 后端 DTO 的前端镜像，字段与 docs/web-api.md 保持一致。 */

export type ActorRole = 'PROJECT_MEMBER' | 'PRODUCT_DECISION_MAKER' | 'TEMPLATE_ADMIN' | 'SYSTEM';

export type WorkflowState =
  | 'REQUIREMENT_CLARIFYING'
  | 'WAITING_USER_CLARIFICATION'
  | 'WAITING_BASELINE_CONFIRM'
  | 'PRD_DRAFTING'
  | 'EXPERT_CONSULTING'
  | 'TEMPLATE_VALIDATING'
  | 'PRD_REVIEWING'
  | 'PRD_REVISING'
  | 'WAITING_USER_DECISION'
  | 'ACCEPTANCE_READY'
  | 'EXPORTED'
  | 'FAILED'
  | 'CANCELLED';

export type ArtifactType = 'REQUIREMENT_BASELINE' | 'PRD' | 'REVIEW_REPORT' | 'EXPERT_MEMO';

export interface ActorIdentity {
  actorId: string;
  role: ActorRole;
  projectId: string;
}

export interface WorkflowSummary {
  workflowId: string;
  projectId: string;
  state: WorkflowState;
  waitingForUser: boolean;
  failed: boolean;
  version: number;
  templateVersion: string;
  boundBaselineVersion: string | null;
  exportedPrdVersion: string | null;
  failureCode: string | null;
  counters: Record<string, number>;
  lastEventSequence: number;
}

export interface Revision {
  version: string;
  sha256: string;
  author: string;
  changeReason: string | null;
  inputVersions: Record<string, string>;
  createdAt: string;
}

export interface Artifact {
  type: ArtifactType;
  revisions: Revision[];
  latestContent: string | null;
}

export interface Finding {
  findingId: string;
  prdVersion: string;
  type: string;
  severity: string;
  status: string;
  description: string;
  prdEvidence: string | null;
  suggestion: string | null;
  resolution: string | null;
  relatedRequirementIds: string[];
}

export interface Decision {
  decisionId: string;
  type: string;
  summary: string;
  rationale: string | null;
  status: 'PENDING' | 'APPROVED' | 'REJECTED';
  relatedRequirementIds: string[];
  relatedConsultationId: string | null;
}

export interface Clarification {
  exchangeId: string;
  questionId: string;
  question: string;
  reason: string | null;
  options: string[];
  impact: string | null;
  recommendation: string | null;
  allowsUndecided: boolean;
  answer: string | null;
  answeredBy: string | null;
  askedAt: string;
  answeredAt: string | null;
  answered: boolean;
}

export interface WorkflowEvent {
  sequence: number;
  type: string;
  fromState: WorkflowState | null;
  toState: WorkflowState;
  command: string | null;
  actor: ActorRole;
  idempotencyKey: string;
  reason: string | null;
  manualOverrideCode: string | null;
  versionAfter: number;
  occurredAt: string;
}

export interface ExportResponse {
  exportedPrdVersion: string;
  prdDownloadPath: string;
  reviewSummaryDownloadPath: string;
}

export interface ApiErrorBody {
  code?: string;
  message?: string;
  path?: string;
  timestamp?: string;
}
