# 导出与三栏工作台

M9 交付物说明。代码在 `throughline-template-engine`（导出渲染）、`throughline-workflow-application`（导出装配）、
`throughline-web-api`（导出下载与查询补充）与 `throughline-workbench`（React + TypeScript + Vite 前端），
实现对应技术方案 §7.8 与 §14.3。

## 1. Markdown 导出器

- `PrdMarkdownExporter`：只渲染通过验收的 PRD 正文，在文档标题之后写入可追溯版本信息：
  PRD 版本、需求基线版本、模板版本、导出时间、内容 SHA-256。
- 允许列表清洗（`MarkdownSanitizer`）：只保留标题、列表、引用、表格、代码围栏与安全的行内格式；
  原始 HTML 标签、HTML 注释与不安全链接（`javascript:`、`vbscript:`、`data:`、`file:`、协议相对地址等）
  在导出时被忽略，不安全链接替换为链接文字；代码围栏内原样保留。
- **不含内部过程产物**：导出输入只有 PRD 修订正文与工作流版本快照；澄清对话、专家咨询原文、
  评审问题、Agent 私有推理都不进入导出文件。
- **渲染失败不推进状态**：`ExportCommandService` 在提交 `EXPORTED` 迁移前先完成渲染校验，
  渲染抛错时事务不提交，工作流保持 `ACCEPTANCE_READY`。
- `ReviewSummaryExporter`：评审摘要单独导出，包含按 PRD 版本归档的评审问题（严重程度、类型、状态、
  说明、依据、建议、处理结论）与用户决策；所有字段按纯文本转义后写入，避免二次 Markdown/HTML 注入。

导出文件头示例：

```markdown
> **导出信息**
>
> - PRD 版本：PRD-v1.1
> - 需求基线版本：REQ-v1.1
> - 模板版本：TPL-v1.0
> - 导出时间：2026-12-22T00:00:00Z
> - 内容 SHA-256：<PRD 原始内容哈希>
```

## 2. HTTP 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/workflows/{id}/export` | 确认验收并导出（高权限）；返回 `exportedPrdVersion` 与两个下载路径 |
| GET | `/api/workflows/{id}/export/prd` | 下载干净的 PRD Markdown（`text/markdown;charset=UTF-8`，附件名 `PRD-vX.Y.md`） |
| GET | `/api/workflows/{id}/export/review-summary` | 单独下载评审摘要（附件名 `PRD-vX.Y-review-summary.md`） |
| GET | `/api/workflows/{id}/artifacts/{type}?version=PRD-v1.0` | 可选版本查询产物内容；缺省返回最新修订 |
| GET | `/api/workflows/{id}/findings?includeClosed=true` | 含已关闭问题的历史评审对照（缺省仍只返回未关闭问题） |
| GET | `/api/workflows/{id}/clarifications` | 澄清问答（含已回答与未回答），供中栏对话与右栏收件箱使用 |
| POST | `/api/handoffs/{packageId}/import` | 导入人工完成的半自动交接结果 |

- 导出下载只允许已确认导出的工作流；未导出返回 409 `PRECONDITION_FAILED`，不存在返回 404 `NOT_FOUND`。
- 导出时间取持久化的 `PRD_EXPORTED` 事件时间，重复下载同一工作流得到逐字一致的 Markdown。
- 交接包导入请求体 `{"payload": "<契约 JSON 对象>"}`；需要启用 WorkBuddy 连接器，校验项目权限
  （项目成员 / 产品决策人）与 JSON 对象语法，保留输入摘要、操作人与时间并写入 `HANDOFF_IMPORT` 审计；
  同一任务重复导入不重复审计。

## 3. SSE 去重与补取

- 后端 `SseEventHub` 在订阅时先按序号补取，再推送增量。
- `/stream` 同时接受 `afterSequence` 与浏览器自动携带的 `Last-Event-ID`，取两者较大值作为补取起点。
- 前端 `WorkflowEventSync`：启动先拉取历史事件，再打开 `EventSource`；每次 `onOpen`（含断线重连）都按
  `afterSequence=lastSequence` 补取遗漏事件；所有来源事件按 `sequence` 去重并升序合并，重复投递与乱序推送
  都不会造成重复或缺口；连接状态切换时同时重新拉取工作流快照，保证断线重连后界面状态一致。

## 4. 三栏工作台

`throughline-workbench` 是独立的 React + TypeScript + Vite 项目：

```bash
cd throughline-workbench
npm install
npm run dev      # http://localhost:5173，/api 代理到 http://localhost:8080
npm test         # vitest：状态归类、事件去重/补取、Markdown 安全解析
npm run build    # tsc --noEmit + vite build
```

后端需通过配置提供项目成员身份，例如：

```bash
--throughline.security.members[0].project=project-1 \
--throughline.security.members[0].actor=owner-1 \
--throughline.security.members[0].role=PRODUCT_DECISION_MAKER \
--throughline.security.members[1].project=project-1 \
--throughline.security.members[1].actor=member-1 \
--throughline.security.members[1].role=PROJECT_MEMBER
```

三栏布局：

- **左栏**：工作流入口（打开 / 新建工作流与身份配置）、阶段流程、循环计数与版本快照、产物及版本入口。
- **中栏**：对话与动态（澄清问答、SSE 事件时间线）、产物预览（按版本查看，安全 Markdown 渲染，不注入 HTML）、
  评审对照（含已关闭问题、处理结论）。
- **右栏**：决策收件箱，统一展示待回答澄清问题、基线确认 / 要求修改、待决定事项（批准 / 拒绝）、
  按需专家咨询、验收并导出、导出文件下载与技术失败提示。

三种状态通过文字、颜色与 `data-status-kind` 同时区分：

| 界面状态 | 判定条件 | 展示 |
| --- | --- | --- |
| 自动处理中 | 非失败、非等待用户、非终态 | 蓝色“自动处理中” |
| 等待用户 | `waitingForUser = true`（三类等待状态） | 琥珀色“等待用户” |
| 技术失败 | `failed = true` 或 `state = FAILED` | 红色“技术失败” + 失败编码 |
| 已导出 / 已取消 | `EXPORTED` / `CANCELLED` | 绿色“已导出” / 灰色“已取消” |

## 5. 本里程碑不做

- Spring AI 增强：直连模型、RAG、pgvector、只读 MCP 工具网关（M10）。
- 企业 SSO / OIDC 与模板管理界面（生产化阶段）。
- 工作流派生产构建产物进 Maven 单体：前端独立构建与测试，后端接口同源代理。
