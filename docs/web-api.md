# Web API、权限骨架与事件流

M7 交付物说明。代码在 `throughline-web-api`，实现对应技术方案 §14.1、§14.2 与 §15。

## 1. 命令接口

接口围绕业务动作设计，不提供通用的“让 Agent 继续聊”入口。所有写操作携带幂等键与期望的工作流版本；
身份来自请求头（`X-Actor-Id` / `X-Actor-Role`），不在请求体里。

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/projects/{projectId}/workflows` | 创建工作流并提交原始需求 |
| POST | `/api/workflows/{id}/clarifications/answers` | 回答澄清问题 |
| POST | `/api/workflows/{id}/baseline/revision-requests` | 要求继续修改需求基线 |
| POST | `/api/workflows/{id}/baseline/confirmations` | 确认冻结需求基线（高权限） |
| POST | `/api/workflows/{id}/consultations` | 按需发起专家咨询 |
| POST | `/api/workflows/{id}/decisions/{decisionId}` | 批准或拒绝待决策事项（高权限） |
| POST | `/api/workflows/{id}/export` | 确认验收并导出（高权限） |

命令成功返回工作流概览；导出返回 `{"exportedPrdVersion": "PRD-v1.1"}`。

## 2. 查询与事件

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/workflows/{id}` | 状态、是否等待用户、是否失败、版本、循环计数、最大事件序号 |
| GET | `/api/workflows/{id}/artifacts/{type}` | 修订列表（版本、哈希、作者、输入版本）与最新内容 |
| GET | `/api/workflows/{id}/findings` | 仍未关闭的评审问题 |
| GET | `/api/workflows/{id}/decisions` | 用户决策 |
| GET | `/api/workflows/{id}/events?afterSequence=N` | 按序号补取事件 |
| GET | `/api/workflows/{id}/stream?afterSequence=N` | SSE 订阅，先补取再推送增量 |

DTO 只暴露界面需要的字段，不暴露领域实体。SSE 事件名固定为 `workflow-event`，`id` 为事件序号，
前端按序号去重；事件只表达可观察进度，不包含模型私有思维链或完整提示词。

## 3. 统一错误模型

`{"code","message","path","timestamp"}`。命令被拒绝不是技术失败，工作流状态不变。

| 状态 | 编码 | 场景 |
| --- | --- | --- |
| 401 | `UNAUTHORIZED` | 缺少或非法的调用身份 |
| 403 | `PERMISSION_DENIED` / `TRANSITION_FORBIDDEN` | 项目权限不足，或角色不允许该迁移 |
| 404 | `NOT_FOUND` | 工作流不存在 |
| 409 | `VERSION_CONFLICT` / `ILLEGAL_TRANSITION` / `GUARD_VIOLATED` / `PRECONDITION_FAILED` | 版本过期、非法迁移、门禁不通过、前置状态不满足 |
| 400 | `INVALID_REQUEST` | 请求内容非法 |

## 4. 权限骨架与审计

- 角色：项目成员 `PROJECT_MEMBER`、产品决策人 `PRODUCT_DECISION_MAKER`、模板管理员 `TEMPLATE_ADMIN`。
- 默认拒绝：成员关系来自配置 `throughline.security.members`，未列出的身份没有任何项目权限。
- 权限校验发生在改变状态之前；领域层再按迁移允许角色二次强制。
- 基线冻结、用户决策与最终导出属于高权限动作，写入 `throughline.audit_log`
  （谁、何时、基于哪个版本、幂等键），不保存完整业务正文；同一命令重放不产生重复审计记录。
- 身份来源在生产化阶段替换为企业 SSO / OIDC，接口层不变。

## 5. 幂等语义

- 同一幂等键重复提交：命令已生效时直接返回成功，不重复推进、不重复写审计。
- 幂等键只在“最近一次已应用命令”范围内识别；若期间已有其他命令（例如 Agent 步骤）推进了工作流，
  重复提交会被状态前置检查拒绝（409），同样不会重复推进。
- 期望版本过期由领域乐观锁拒绝，返回 409 `VERSION_CONFLICT`。

## 6. 本里程碑不做

- 前端三栏工作台（M9）。
- 真实 Codex / WorkBuddy 连接器（M8）；当前由可回放 Fake 驱动。
- 企业 SSO / OIDC 接入与模板管理动作（生产化阶段）。
