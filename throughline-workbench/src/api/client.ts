import type {
  ActorIdentity,
  ApiErrorBody,
  Artifact,
  ArtifactType,
  Clarification,
  Decision,
  ExportResponse,
  Finding,
  WorkflowEvent,
  WorkflowSummary,
} from './types';

/** 统一的 API 错误：保留 HTTP 状态与后端错误编码，便于界面区分 409/403 等场景。 */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;

  constructor(status: number, code: string, message: string) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
  }
}

export function describeError(error: unknown): string {
  if (error instanceof ApiError) {
    return `${error.message}（${error.code}）`;
  }
  if (error instanceof Error) {
    return error.message;
  }
  return String(error);
}

export interface ApiClientOptions {
  /** 默认同源；Vite 开发服务器通过代理转发 /api。 */
  baseUrl?: string;
  fetchImpl?: typeof fetch;
}

/** 工作台后端客户端（对应 docs/web-api.md）。 */
export class ThroughlineApi {
  private readonly baseUrl: string;
  private readonly fetchImpl: typeof fetch;

  constructor(options: ApiClientOptions = {}) {
    this.baseUrl = (options.baseUrl ?? '').replace(/\/$/, '');
    this.fetchImpl = options.fetchImpl ?? ((input, init) => fetch(input, init));
  }

  async getSummary(workflowId: string): Promise<WorkflowSummary> {
    return this.request<WorkflowSummary>('GET', `/api/workflows/${encodeURIComponent(workflowId)}`);
  }

  async getArtifact(workflowId: string, type: ArtifactType, version?: string | null): Promise<Artifact> {
    const query = version ? `?version=${encodeURIComponent(version)}` : '';
    return this.request<Artifact>(
      'GET',
      `/api/workflows/${encodeURIComponent(workflowId)}/artifacts/${type}${query}`,
    );
  }

  async getFindings(workflowId: string, includeClosed: boolean): Promise<Finding[]> {
    const query = includeClosed ? '?includeClosed=true' : '';
    return this.request<Finding[]>('GET', `/api/workflows/${encodeURIComponent(workflowId)}/findings${query}`);
  }

  async getDecisions(workflowId: string): Promise<Decision[]> {
    return this.request<Decision[]>('GET', `/api/workflows/${encodeURIComponent(workflowId)}/decisions`);
  }

  async getClarifications(workflowId: string): Promise<Clarification[]> {
    return this.request<Clarification[]>('GET', `/api/workflows/${encodeURIComponent(workflowId)}/clarifications`);
  }

  async getEvents(workflowId: string, afterSequence: number): Promise<WorkflowEvent[]> {
    return this.request<WorkflowEvent[]>(
      'GET',
      `/api/workflows/${encodeURIComponent(workflowId)}/events?afterSequence=${afterSequence}`,
    );
  }

  streamUrl(workflowId: string, afterSequence: number): string {
    return `${this.baseUrl}/api/workflows/${encodeURIComponent(workflowId)}/stream?afterSequence=${afterSequence}`;
  }

  async createWorkflow(
    projectId: string,
    templateVersion: string,
    rawRequirement: string,
    actor: ActorIdentity,
    idempotencyKey: string,
  ): Promise<WorkflowSummary> {
    return this.request<WorkflowSummary>(
      'POST',
      `/api/projects/${encodeURIComponent(projectId)}/workflows`,
      { templateVersion, rawRequirement, idempotencyKey },
      actor,
    );
  }

  async answerClarifications(
    workflowId: string,
    answers: Record<string, string>,
    actor: ActorIdentity,
    expectedVersion: number,
    idempotencyKey: string,
  ): Promise<WorkflowSummary> {
    return this.request<WorkflowSummary>(
      'POST',
      `/api/workflows/${encodeURIComponent(workflowId)}/clarifications/answers`,
      { answers, idempotencyKey, expectedVersion },
      actor,
    );
  }

  async requestBaselineRevision(
    workflowId: string,
    actor: ActorIdentity,
    expectedVersion: number,
    idempotencyKey: string,
  ): Promise<WorkflowSummary> {
    return this.request<WorkflowSummary>(
      'POST',
      `/api/workflows/${encodeURIComponent(workflowId)}/baseline/revision-requests`,
      { idempotencyKey, expectedVersion },
      actor,
    );
  }

  async confirmBaseline(
    workflowId: string,
    actor: ActorIdentity,
    expectedVersion: number,
    idempotencyKey: string,
  ): Promise<WorkflowSummary> {
    return this.request<WorkflowSummary>(
      'POST',
      `/api/workflows/${encodeURIComponent(workflowId)}/baseline/confirmations`,
      { idempotencyKey, expectedVersion },
      actor,
    );
  }

  async requestConsultation(
    workflowId: string,
    topic: string,
    question: string,
    actor: ActorIdentity,
    expectedVersion: number,
    idempotencyKey: string,
  ): Promise<WorkflowSummary> {
    return this.request<WorkflowSummary>(
      'POST',
      `/api/workflows/${encodeURIComponent(workflowId)}/consultations`,
      { topic, question, idempotencyKey, expectedVersion },
      actor,
    );
  }

  async decide(
    workflowId: string,
    decisionId: string,
    approve: boolean,
    actor: ActorIdentity,
    expectedVersion: number,
    idempotencyKey: string,
  ): Promise<WorkflowSummary> {
    return this.request<WorkflowSummary>(
      'POST',
      `/api/workflows/${encodeURIComponent(workflowId)}/decisions/${encodeURIComponent(decisionId)}`,
      { approve, idempotencyKey, expectedVersion },
      actor,
    );
  }

  async exportPrd(
    workflowId: string,
    actor: ActorIdentity,
    expectedVersion: number,
    idempotencyKey: string,
  ): Promise<ExportResponse> {
    return this.request<ExportResponse>(
      'POST',
      `/api/workflows/${encodeURIComponent(workflowId)}/export`,
      { idempotencyKey, expectedVersion },
      actor,
    );
  }

  prdDownloadUrl(workflowId: string): string {
    return `${this.baseUrl}/api/workflows/${encodeURIComponent(workflowId)}/export/prd`;
  }

  reviewSummaryDownloadUrl(workflowId: string): string {
    return `${this.baseUrl}/api/workflows/${encodeURIComponent(workflowId)}/export/review-summary`;
  }

  private async request<T>(
    method: 'GET' | 'POST',
    path: string,
    body?: unknown,
    actor?: ActorIdentity,
  ): Promise<T> {
    const headers: Record<string, string> = { Accept: 'application/json' };
    if (body !== undefined) {
      headers['Content-Type'] = 'application/json';
    }
    if (actor) {
      headers['X-Actor-Id'] = actor.actorId;
      headers['X-Actor-Role'] = actor.role;
    }
    let response: Response;
    try {
      response = await this.fetchImpl(`${this.baseUrl}${path}`, {
        method,
        headers,
        body: body === undefined ? undefined : JSON.stringify(body),
      });
    } catch (error) {
      throw new ApiError(0, 'NETWORK_ERROR', `无法连接后端服务：${String((error as Error).message ?? error)}`);
    }
    const text = await response.text();
    const parsed = parseJson(text);
    if (!response.ok) {
      const errorBody = (parsed ?? {}) as ApiErrorBody;
      throw new ApiError(
        response.status,
        errorBody.code ?? `HTTP_${response.status}`,
        errorBody.message ?? (text || `请求失败：HTTP ${response.status}`),
      );
    }
    return parsed as T;
  }
}

function parseJson(text: string): unknown {
  if (!text) {
    return null;
  }
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}
