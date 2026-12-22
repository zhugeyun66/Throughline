import { describe, expect, it } from 'vitest';
import type { WorkflowState, WorkflowSummary } from '../api/types';
import {
  currentStageIndex,
  decisionStatusLabel,
  decisionTypeLabel,
  deriveStatus,
  presentStatus,
  STATE_LABELS,
  STAGES,
} from './workflowStatus';

function summary(state: WorkflowState, waitingForUser = false, failed = false): WorkflowSummary {
  return {
    workflowId: 'wf-1',
    projectId: 'project-1',
    state,
    waitingForUser,
    failed,
    version: 1,
    templateVersion: 'TPL-v1.0',
    boundBaselineVersion: null,
    exportedPrdVersion: null,
    failureCode: null,
    counters: {},
    lastEventSequence: 1,
  };
}

describe('workflowStatus', () => {
  it('distinguishes auto-processing, waiting-for-user and technical-failure states', () => {
    expect(deriveStatus(summary('PRD_DRAFTING'))).toBe('AUTO_PROCESSING');
    expect(deriveStatus(summary('WAITING_USER_CLARIFICATION', true))).toBe('WAITING_USER');
    expect(deriveStatus(summary('WAITING_BASELINE_CONFIRM', true))).toBe('WAITING_USER');
    expect(deriveStatus(summary('WAITING_USER_DECISION', true))).toBe('WAITING_USER');
    expect(deriveStatus(summary('FAILED', false, true))).toBe('TECH_FAILED');
    expect(deriveStatus(summary('EXPORTED'))).toBe('COMPLETED');
    expect(deriveStatus(summary('CANCELLED'))).toBe('CANCELLED');
  });

  it('prioritises failure over waiting flags and exposes distinct labels', () => {
    expect(deriveStatus(summary('WAITING_USER_DECISION', true, true))).toBe('TECH_FAILED');
    expect(deriveStatus(summary('FAILED'))).toBe('TECH_FAILED');

    const labels = (['PRD_DRAFTING', 'WAITING_USER_DECISION', 'FAILED'] as WorkflowState[]).map((state) => {
      const result = presentStatus(summary(state, state !== 'PRD_DRAFTING' && state !== 'FAILED', state === 'FAILED'));
      return `${result.kind}:${result.label}`;
    });
    expect(labels).toEqual(['AUTO_PROCESSING:自动处理中', 'WAITING_USER:等待用户', 'TECH_FAILED:技术失败']);
    expect(new Set(labels).size).toBe(3);
  });

  it('maps every workflow state to a stage and a Chinese label', () => {
    const states: WorkflowState[] = [
      'REQUIREMENT_CLARIFYING',
      'WAITING_USER_CLARIFICATION',
      'WAITING_USER_DECISION',
      'PRD_DRAFTING',
      'EXPERT_CONSULTING',
      'TEMPLATE_VALIDATING',
      'PRD_REVIEWING',
      'PRD_REVISING',
      'WAITING_BASELINE_CONFIRM',
      'ACCEPTANCE_READY',
      'EXPORTED',
      'FAILED',
      'CANCELLED',
    ];
    for (const state of states) {
      expect(STATE_LABELS[state]).toBeTruthy();
    }
    expect(currentStageIndex('REQUIREMENT_CLARIFYING')).toBe(0);
    expect(currentStageIndex('WAITING_BASELINE_CONFIRM')).toBe(1);
    expect(currentStageIndex('EXPERT_CONSULTING')).toBe(2);
    expect(currentStageIndex('PRD_REVISING')).toBe(3);
    expect(currentStageIndex('ACCEPTANCE_READY')).toBe(4);
    expect(currentStageIndex('EXPORTED')).toBe(4);
    expect(currentStageIndex('FAILED')).toBe(-1);
    expect(currentStageIndex('CANCELLED')).toBe(-1);
    expect(STAGES).toHaveLength(5);
  });

  it('provides readable labels for decisions', () => {
    expect(decisionTypeLabel('BASELINE_CHANGE')).toBe('基线变更');
    expect(decisionTypeLabel('SCOPE_ADDITION')).toBe('范围新增');
    expect(decisionTypeLabel('DISPUTE_RULING')).toBe('争议裁决');
    expect(decisionTypeLabel('RISK_ACCEPTANCE')).toBe('风险接受');
    expect(decisionTypeLabel('EXPERT_ADVICE')).toBe('专家建议采纳');
    expect(decisionTypeLabel('OPEN_ITEM_ACCEPTANCE')).toBe('未决事项接受');
    expect(decisionTypeLabel('UNKNOWN' as never)).toBe('UNKNOWN');
    expect(decisionStatusLabel('PENDING')).toBe('待决定');
    expect(decisionStatusLabel('APPROVED')).toBe('已批准');
    expect(decisionStatusLabel('REJECTED')).toBe('已拒绝');
    expect(decisionStatusLabel('OTHER' as never)).toBe('OTHER');
  });
});
