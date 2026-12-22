import type { ActorRole, Decision, WorkflowState, WorkflowSummary } from '../api/types';

/** 界面三态：正在自动处理 / 等待用户 / 技术失败；另有完成与取消两个终态。 */
export type StatusKind = 'AUTO_PROCESSING' | 'WAITING_USER' | 'TECH_FAILED' | 'COMPLETED' | 'CANCELLED';

export interface StatusPresentation {
  kind: StatusKind;
  label: string;
  description: string;
}

type StatusSource = Pick<WorkflowSummary, 'state' | 'waitingForUser' | 'failed'>;
/** 状态归类：技术失败 > 等待用户 > 已导出/已取消 > 自动处理。 */
export function deriveStatus(summary: StatusSource): StatusKind {
  if (summary.failed || summary.state === 'FAILED') {
    return 'TECH_FAILED';
  }
  if (summary.waitingForUser) {
    return 'WAITING_USER';
  }
  if (summary.state === 'EXPORTED') {
    return 'COMPLETED';
  }
  if (summary.state === 'CANCELLED') {
    return 'CANCELLED';
  }
  return 'AUTO_PROCESSING';
}

const PRESENTATION: Record<StatusKind, Omit<StatusPresentation, 'kind'>> = {
  AUTO_PROCESSING: { label: '自动处理中', description: '后台 Agent 步骤正在自动推进，无需人工介入' },
  WAITING_USER: { label: '等待用户', description: '需要你在右侧决策收件箱或中栏对话中处理' },
  TECH_FAILED: { label: '技术失败', description: '后台步骤技术失败，工作流已进入失败状态' },
  COMPLETED: { label: '已导出', description: '验收通过并已导出干净的 PRD 文件' },
  CANCELLED: { label: '已取消', description: '工作流已被取消' },
};

export function presentStatus(summary: StatusSource): StatusPresentation {
  const kind = deriveStatus(summary);
  return { kind, ...PRESENTATION[kind] };
}

export const STATE_LABELS: Record<WorkflowState, string> = {
  REQUIREMENT_CLARIFYING: '需求澄清中',
  WAITING_USER_CLARIFICATION: '等待回答澄清问题',
  WAITING_BASELINE_CONFIRM: '等待确认需求基线',
  PRD_DRAFTING: 'PRD 编写中',
  EXPERT_CONSULTING: '专家咨询中',
  TEMPLATE_VALIDATING: '模板结构校验中',
  PRD_REVIEWING: 'Codex 独立评审中',
  PRD_REVISING: '按评审意见修订中',
  WAITING_USER_DECISION: '等待用户决策',
  ACCEPTANCE_READY: '验收就绪，可导出',
  EXPORTED: '已导出',
  FAILED: '技术失败',
  CANCELLED: '已取消',
};

export interface StageDefinition {
  key: string;
  label: string;
  states: WorkflowState[];
}

/** 左栏阶段流程（需求 → 冻结 → 编写 → 评审 → 验收导出）。 */
export const STAGES: StageDefinition[] = [
  { key: 'clarify', label: '需求澄清', states: ['REQUIREMENT_CLARIFYING', 'WAITING_USER_CLARIFICATION'] },
  { key: 'freeze', label: '需求冻结', states: ['WAITING_BASELINE_CONFIRM'] },
  {
    key: 'draft',
    label: '编写与校验',
    states: ['PRD_DRAFTING', 'EXPERT_CONSULTING', 'TEMPLATE_VALIDATING'],
  },
  {
    key: 'review',
    label: '评审与修订',
    states: ['PRD_REVIEWING', 'PRD_REVISING', 'WAITING_USER_DECISION'],
  },
  { key: 'deliver', label: '验收与导出', states: ['ACCEPTANCE_READY', 'EXPORTED'] },
];

/** 当前状态所属阶段下标；FAILED / CANCELLED 等非阶段状态返回 -1。 */
export function currentStageIndex(state: WorkflowState): number {
  return STAGES.findIndex((stage) => stage.states.includes(state));
}

export const ACTOR_ROLE_LABELS: Record<ActorRole, string> = {
  PRODUCT_DECISION_MAKER: '产品决策人',
  PROJECT_MEMBER: '项目成员',
  TEMPLATE_ADMIN: '模板管理员',
  SYSTEM: '系统',
};

export function decisionTypeLabel(type: Decision['type']): string {
  switch (type) {
    case 'BASELINE_CHANGE':
      return '基线变更';
    case 'SCOPE_ADDITION':
      return '范围新增';
    case 'DISPUTE_RULING':
      return '争议裁决';
    case 'RISK_ACCEPTANCE':
      return '风险接受';
    case 'EXPERT_ADVICE':
      return '专家建议采纳';
    case 'OPEN_ITEM_ACCEPTANCE':
      return '未决事项接受';
    default:
      return type;
  }
}

export function decisionStatusLabel(status: Decision['status']): string {
  switch (status) {
    case 'PENDING':
      return '待决定';
    case 'APPROVED':
      return '已批准';
    case 'REJECTED':
      return '已拒绝';
    default:
      return status;
  }
}
