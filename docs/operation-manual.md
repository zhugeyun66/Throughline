# Throughline 三栏工作台操作说明手册

适用入口：`http://localhost:5173/`（前端 Vite 开发服务器，`/api` 代理到后端 `http://localhost:8080`）。
本手册覆盖日常使用流程、页面元素、角色权限、状态含义、常见问题与 API 操作。部署与运维命令见
[`startup-and-deployment-guide.md`](startup-and-deployment-guide.md) 与 [`deployment-and-operations.md`](deployment-and-operations.md)。

> 截图说明：文中的界面截图取自当前运行中的前端页面；截图里的工作流、PRD 与评审数据为操作演示样例，
> 实际内容以你的工作流真实数据为准。HTML 版见 [`operation-manual.html`](operation-manual.html)（可离线打开、点击截图放大）。

---

## 1. 访问前检查

1. **后端已启动**：浏览器访问 `http://localhost:8080/actuator/health`，应返回 `{"status":"UP"}`。
2. **前端已启动**：打开 `http://localhost:5173/`，能看到“Throughline 主线”标题与“工作流入口”面板。
3. **数据库连接正常**：后端首次启动会自动执行 Flyway 建表（V1–V6 + `agentscope_runtime` V1–V2）；
   若页面提示无法创建工作流/加载失败，查看后端控制台日志与数据库连接配置（`.env`）。
4. **身份已配置**：后端默认拒绝未配置成员。本地 `.env` 默认提供两个演示身份：

   | 项目 ID | 操作人 | 角色 | 说明 |
   | --- | --- | --- | --- |
   | `project-1` | `owner-1` | 产品决策人 `PRODUCT_DECISION_MAKER` | 可确认基线、批准/拒绝决策、验收导出、查审计 |
   | `project-1` | `member-1` | 项目成员 `PROJECT_MEMBER` | 可回答澄清、要求修改基线、发起咨询等 |

   如果修改了 `.env` 中的成员配置，页面左侧“身份”栏里的**项目 ID、操作人、角色**必须与后端配置一致。
5. **自动化说明**：默认未启用 Codex / WorkBuddy 连接器时，创建的工作流不会自动产生 Agent 结果，
   任务会停留在 Outbox 等待；完整自动闭环需在后端配置外部连接器（见 `docs/external-connectors.md`）。
   页面仍可正常进行身份、创建、查询、导出权限与审计等操作；已有推进到各阶段的工作流可按下面步骤处理。

---

## 2. 页面布局

页面为三栏工作台，顶栏展示品牌、当前状态徽标与事件流连接状态：

| 区域 | 内容 |
| --- | --- |
| 顶栏 | “Throughline 主线”标题、当前工作流状态徽标（颜色 + 文案 + 状态编码）、SSE 同步状态（连接中 / 实时同步中 / 连接中断，重连并补取事件中） |
| 左栏 | **工作流入口**（打开/新建工作流、身份配置）、**阶段流程**（五阶段进度、循环计数、模板/基线/导出版本）、**产物与版本**（PRD 与需求基线的修订列表） |
| 中栏 | 三个页签：**对话与动态**、**产物预览**、**评审对照** |
| 右栏 | **决策收件箱**：待回答澄清、基线确认/要求修改、待决定事项、按需专家咨询、验收导出、已导出下载、技术失败提示、历史决策 |

页面宽度较窄或浏览器缩放较大时，三栏会自动折叠为单列纵向布局（中栏在前）。

![图 1 工作流入口与引导页（尚未打开工作流时）](images/operation-manual/01-onboarding.png)

---

## 3. 完整操作流程（从创建到导出）

### 第 1 步：设置身份与项目

1. 在左栏“工作流入口” → “身份”区确认：
   - **项目 ID**：`project-1`
   - **操作人**：`owner-1`（产品决策人）或 `member-1`（项目成员）
   - **角色**：与操作人匹配的角色下拉选项。
2. 身份信息会保存在浏览器本地存储（`localStorage`）中，刷新后保留。

> 需要高权限操作时，在左栏切换为 `owner-1` + `产品决策人`；仅需回答澄清/要求修改时，可切换为 `member-1` + `项目成员`。
> 权限由后端强制校验；无权限时按钮会被禁用或提示需要切换角色。

### 第 2 步：新建工作流

1. 点击左栏“**+ 新建工作流**”，展开表单。
2. 在“原始需求”中填写业务需求描述（例如登录规则、业务目标、约束等）。
3. “模板版本”默认 `TPL-v1.0`（与后端模板目录一致）。
4. 点击“**创建工作流**”。
5. 创建成功后自动进入该工作流页面，浏览器地址会记住工作流（刷新后仍打开同一工作流），左栏显示阶段流程、中栏显示对话/动态、右栏显示决策收件箱。

### 第 3 步：查看状态与阶段

- 左栏“**阶段流程**”按顺序展示五个阶段：
  1. 需求澄清
  2. 需求冻结
  3. 编写与校验
  4. 评审与修订
  5. 验收与导出
- 当前阶段会高亮，已完成阶段带绿色序号；下方展示模板版本、需求基线、导出 PRD、工作流版本及循环计数
  （自动修订轮次、自动咨询次数、按需咨询次数、结构返工次数、自动失败重试）。
- 顶栏状态徽标区分：
  - **自动处理中**（蓝）：系统/Agent 步骤运行中；
  - **等待用户**（琥珀）：需要你处理右栏收件箱或中栏澄清问答；
  - **技术失败**（红）：工作流进入 `FAILED`，显示失败编码；
  - **已导出**（绿）/ **已取消**（灰）：终态。

### 第 4 步：回答澄清问题

当状态为“等待用户”且右栏出现“**待回答**”卡片时：

1. 点击右栏的“**去中栏对话回答**”（或直接点击中栏“**对话与动态**”页签）。
2. 在“**待回答的澄清问题**”区域查看问题编号、问题正文、提问原因、不回答的影响、推荐项。
3. 回答方式任选其一：
   - 点击可选项按钮（如“锁定 15 分钟”）快速填入；支持“暂不确定”的问题会显示对应按钮；
   - 在文本框中自行填写回答。
4. 点击“**提交回答**”。提交成功后：
   - 问题进入“需求澄清记录”并显示回答人、时间；
   - 工作流回到 `REQUIREMENT_CLARIFYING`，需要重新分析（若连接器工作，后续自动推进）。
5. 若提示“请至少回答一个问题”，先点击选项或填写文本再提交。

![图 2 等待用户回答澄清问题：左栏阶段流程、中栏问答与动态、右栏决策收件箱同步展示](images/operation-manual/02-clarification.png)

### 第 5 步：确认需求基线（或要求继续修改）

当状态为“等待用户”且右栏出现“**基线确认**”卡片时：

- **确认冻结需求基线**（高权限）：切换到 `owner-1` + `产品决策人` 后点击“确认冻结需求基线”。
  冻结后基线版本绑定到工作流，左栏“需求基线”显示版本号，PRD 后续只能基于该版本范围编写。
- **要求继续修改**：项目成员或产品决策人均可点击“要求继续修改”，工作流回到需求澄清，等待继续调整。
- 若提示 `需要切换到“产品决策人”角色才能执行此动作`，请在左栏切换身份后再试。

![图 3 等待确认需求基线：右栏出现“确认冻结需求基线 / 要求继续修改”操作卡片](images/operation-manual/03-baseline-confirm.png)

### 第 6 步：PRD 编写、评审与待决定事项

1. 需求冻结后，工作流进入 PRD 编写/校验/评审阶段（状态自动推进，或等待后台 Worker 处理）。
2. 在左栏“**产物与版本**”：
   - PRD：列出全部修订版本（最新版本 + 历史版本）、作者、哈希、创建时间、变更说明；
   - 需求基线：列出候选/冻结/取代版本。
   - 点击任意修订可跳到中栏“**产物预览**”查看该版本内容与输入版本（模板、需求基线）。
3. 若状态为 `PRD_DRAFTING`，右栏会出现“**按需专家咨询**”卡片：
   - 填写“咨询主题”（如“登录安全规则”）与“向产品需求专家提出的问题”，点击“**发起咨询**”。
4. 当状态为 `WAITING_USER_DECISION` 时，右栏会列出待决定事项（如专家建议采纳、基线变更、范围新增、争议裁决、风险接受）：
   - 切换到 `owner-1` + `产品决策人`；
   - 阅读摘要、依据与关联需求条目；
   - 点击“**批准**”或“**拒绝**”。拒绝同样会记录并推动流程继续。
5. 中栏“**评审对照**”页签按 PRD 版本归档展示评审问题（含已关闭问题、严重程度、类型、状态、问题描述、
   PRD 依据、修订建议、处理结论、关联需求条目）。评审问题状态中 `RESOLVED`/`WITHDRAWN` 表示已关闭。

![图 4 评审对照与待决定事项：评审问题按 PRD 版本展示，右栏对待决策事项提供批准 / 拒绝](images/operation-manual/04-review-findings.png)

### 第 7 步：验收并导出

1. 当状态变为 `ACCEPTANCE_READY`（“验收就绪，可导出”）时，右栏出现“**验收就绪**”卡片。
2. 切换到 `owner-1` + `产品决策人`，点击“**确认验收并导出**”。
3. 导出成功后状态变为 `EXPORTED`，右栏“**已导出**”卡片显示导出的 PRD 版本（如 `PRD-v1.1`），并提供两个下载：
   - **下载 PRD Markdown**：干净的 PRD 文件（含标题后的导出信息：PRD 版本、需求基线版本、模板版本、导出时间、内容 SHA-256；
     已清洗 HTML 注释/标签与不安全链接，不含内部讨论/私有推理/未批准意见）；
   - **下载评审摘要**：单独导出的评审问题与用户决策摘要。
4. 两个文件可直接点击打开或“另存为”；重复下载内容一致（导出时间取持久化导出事件时间）。
5. 导出动作只允许产品决策人；项目成员点击前需切换角色。

![图 5 验收就绪：中栏“产物预览”渲染最新 PRD，右栏出现“确认验收并导出”卡片](images/operation-manual/05-prd-preview.png)

![图 6 已导出：右栏显示导出的 PRD 版本，并提供“下载 PRD Markdown / 下载评审摘要”](images/operation-manual/06-exported.png)

### 第 8 步：查看历史与审计

- **产物历史**：左栏版本列表点击任意版本；中栏“产物预览”顶部展示版本、作者、时间、sha256 摘要与输入版本（模板、需求基线）。
- **工作流动态**：中栏“对话与动态”→“工作流动态”按事件序号倒序展示（最新在最上），含事件序号、时间、触发角色、
  状态迁移、命令、原因与人工越过标记；SSE 断线重连会自动补取并去重。
- **审计查询（高权限）**：项目决策人可访问 `GET /api/projects/{projectId}/audit`（请求头带 `X-Actor-Id`、`X-Actor-Role`），
  查看基线冻结、用户决策、导出、交接导入等高权限动作记录（不包含完整业务正文）。

### 第 9 步：切换/离开工作流

- 打开其他工作流：在左栏“工作流 ID”输入框粘贴其他 UUID，点击“**打开**”。
- 离开当前工作流：点击左栏“工作流入口”右上角“**离开当前工作流**”，回到引导页，可新建或打开其他工作流。
- 刷新页面：保留上次工作流 ID 与身份；若工作流已不存在，会显示“无法加载工作流”与返回入口按钮。

---

## 4. 页面元素与按钮速查

### 左栏

| 元素 | 说明 |
| --- | --- |
| 工作流入口 → 工作流 ID + 打开 | 输入已有工作流 UUID 打开；回车也可触发 |
| 身份（项目 ID / 操作人 / 角色） | 决定后续命令的 `X-Actor-Id` 与 `X-Actor-Role`；改动即时保存 |
| + 新建工作流 / 创建工作流 | 填写原始需求与模板版本后创建 |
| 离开当前工作流 | 清除当前工作流选择（不清除数据） |
| 阶段流程 | 展示当前阶段、全部状态、循环计数与关键版本 |
| 产物与版本 | 点击“最新”或具体版本，切换中栏产物预览 |

### 中栏

| 页签 | 内容 |
| --- | --- |
| 对话与动态 | 待回答澄清问题（选项 + 文本框 + 提交回答）、全部澄清问答记录、工作流事件时间线 |
| 产物预览 | 当前选中的 PRD / 需求基线版本内容（安全 Markdown 渲染，不执行 HTML/脚本） |
| 评审对照 | 全部评审问题（按 PRD 版本分组），含状态与处理结论 |

### 右栏（决策收件箱）

| 状态/卡片 | 可用操作 |
| --- | --- |
| 待回答澄清 | “去中栏对话回答” |
| 基线确认（`WAITING_BASELINE_CONFIRM`） | 确认冻结需求基线（决策人）/ 要求继续修改 |
| 待决定事项（`PENDING` 决策） | 批准 / 拒绝（决策人） |
| 按需专家咨询（`PRD_DRAFTING`） | 填写主题与问题，发起咨询 |
| 验收就绪（`ACCEPTANCE_READY`） | 确认验收并导出（决策人） |
| 已导出（`EXPORTED`） | 下载 PRD Markdown / 下载评审摘要 |
| 技术失败（`FAILED`） | 显示失败编码，等待运维/人工重试恢复 |
| 历史决策 | 展示已批准/已拒绝决策及摘要 |

---

## 5. 状态、权限与错误说明

### 工作流状态与界面归类

| 界面状态 | 对应工作流状态 |
| --- | --- |
| 自动处理中 | `REQUIREMENT_CLARIFYING`、`PRD_DRAFTING`、`EXPERT_CONSULTING`、`TEMPLATE_VALIDATING`、`PRD_REVIEWING`、`PRD_REVISING` |
| 等待用户 | `WAITING_USER_CLARIFICATION`、`WAITING_BASELINE_CONFIRM`、`WAITING_USER_DECISION` |
| 技术失败 | `FAILED`（可重试/人工恢复） |
| 已导出 | `EXPORTED`（终态） |
| 已取消 | `CANCELLED`（终态） |
| 验收就绪 | `ACCEPTANCE_READY`（状态徽标显示“自动处理中”，右栏出现验收就绪卡片） |

![图 7 技术失败状态：顶栏状态徽标、失败编码与右栏失败提示（不可继续操作，需运维恢复）](images/operation-manual/07-failed.png)

### 角色权限矩阵

| 操作 | 项目成员 | 产品决策人 |
| --- | --- | --- |
| 创建/打开工作流、查询、查看产物与事件 | 是 | 是 |
| 回答澄清问题 | 是 | 是 |
| 要求继续修改需求基线 | 是 | 是 |
| 发起按需专家咨询 | 是 | 是 |
| 确认冻结需求基线 | 否（403） | 是 |
| 批准/拒绝待决策事项、风险接受 | 否（403） | 是 |
| 确认验收并导出 | 否（403） | 是 |
| 查询项目审计记录 | 否 | 是 |

模板管理员 `TEMPLATE_ADMIN` 为后续模板管理预留角色，当前不提供模板管理界面。

### 常见提示与处理

| 页面提示/现象 | 原因与处理 |
| --- | --- |
| 顶部红条 `...（PERMISSION_DENIED）` | 当前操作人/角色未被授权。检查左栏身份是否与 `.env` 的成员配置一致；高权限动作切到 `owner-1` + 产品决策人 |
| 顶部红条 `...（VERSION_CONFLICT）` | 页面数据落后于服务端（其他操作已推进版本）。页面会自动刷新概览，重试当前操作即可 |
| 顶部红条 `...（PRECONDITION_FAILED）` | 当前状态不允许该操作（例如未到等待基线确认、未导出直接下载）。刷新查看右栏对应卡片 |
| `429 RATE_LIMITED` | `/api/**` 请求超过滑动窗口限流（本地默认 300 次/60 秒）。稍后重试或检查是否有多余刷新请求 |
| `Unable to load workflow` / “无法加载工作流” | 工作流 UUID 不存在、后端未启动或数据库连接失败。检查后端健康检查与日志，返回工作流入口重新打开 |
| 创建工作流后一直“自动处理中” | 未启用 Codex/WorkBuddy 连接器，Agent 任务未被处理；检查 `.env` 连接器开关与后端 Outbox 日志 |
| 状态“技术失败” | 查看状态徽标后的失败编码、后端日志与 `agent_run` 错误摘要；修复后由运维/人工重试恢复（界面不直接提供重试按钮） |
| 连接状态显示“连接中断，重连并补取事件中…” | 后端重启或网络中断；恢复后前端会按事件序号补取并去重，无需刷新；若长期无法恢复检查后端与代理是否支持 SSE 长连接 |
| 产物预览空白 / 无版本 | 该阶段尚未产生对应产物（如未冻结需求时无基线修订）；等待流程推进或检查任务日志 |
| 下载 PRD / 评审摘要 409 | 尚未完成导出；需先 `ACCEPTANCE_READY` 并由产品决策人确认导出（状态变为 `EXPORTED`） |
| 页面样式/数据异常 | 浏览器强制刷新（Ctrl+F5）；仍有问题查看浏览器控制台与后端日志 |

> 本地身份与当前工作流保存在浏览器 `localStorage`（键 `throughline.identity`、`throughline.workflowId`）。
> 要重置界面状态，可在浏览器开发者工具中清除该站点 localStorage 后刷新。

---

## 6. API 快速操作（可选，curl 示例）

前端页面即调用以下 REST 接口；也可用 curl/Postman 验证（本地后端 `http://localhost:8080`，前端通过 `/api` 代理）：

```bash
# 1) 创建工作流（返回 workflowId）
curl -s -X POST http://localhost:8080/api/projects/project-1/workflows \
  -H 'Content-Type: application/json' \
  -H 'X-Actor-Id: owner-1' -H 'X-Actor-Role: PRODUCT_DECISION_MAKER' \
  -d '{"templateVersion":"TPL-v1.0","rawRequirement":"示例需求","idempotencyKey":"create-1"}'

# 2) 查询概览 / 澄清问答 / 决策 / 评审问题
curl -s http://localhost:8080/api/workflows/<workflowId>
curl -s http://localhost:8080/api/workflows/<workflowId>/clarifications
curl -s http://localhost:8080/api/workflows/<workflowId>/decisions
curl -s "http://localhost:8080/api/workflows/<workflowId>/findings?includeClosed=true"

# 3) 回答澄清（answers 键为 clarifications 返回的 exchangeId；expectedVersion 取概览 version）
curl -s -X POST http://localhost:8080/api/workflows/<workflowId>/clarifications/answers \
  -H 'Content-Type: application/json' \
  -H 'X-Actor-Id: member-1' -H 'X-Actor-Role: PROJECT_MEMBER' \
  -d '{"answers":{"<exchangeId>":"锁定 15 分钟"},"idempotencyKey":"answer-1","expectedVersion":<version>}'

# 4) 确认冻结基线（产品决策人）
curl -s -X POST http://localhost:8080/api/workflows/<workflowId>/baseline/confirmations \
  -H 'Content-Type: application/json' \
  -H 'X-Actor-Id: owner-1' -H 'X-Actor-Role: PRODUCT_DECISION_MAKER' \
  -d '{"idempotencyKey":"confirm-1","expectedVersion":<version>}'

# 5) 导出并下载
curl -s -X POST http://localhost:8080/api/workflows/<workflowId>/export \
  -H 'Content-Type: application/json' \
  -H 'X-Actor-Id: owner-1' -H 'X-Actor-Role: PRODUCT_DECISION_MAKER' \
  -d '{"idempotencyKey":"export-1","expectedVersion":<version>}'
curl -s http://localhost:8080/api/workflows/<workflowId>/export/prd -o PRD.md
curl -s http://localhost:8080/api/workflows/<workflowId>/export/review-summary -o review-summary.md

# 6) 事件补取与 SSE 订阅（afterSequence 为已收到的最大序号）
curl -s "http://localhost:8080/api/workflows/<workflowId>/events?afterSequence=0"
curl -N "http://localhost:8080/api/workflows/<workflowId>/stream?afterSequence=0"

# 7) 项目审计（仅产品决策人）
curl -s http://localhost:8080/api/projects/project-1/audit \
  -H 'X-Actor-Id: owner-1' -H 'X-Actor-Role: PRODUCT_DECISION_MAKER'
```

- 幂等：写接口携带 `idempotencyKey`；重复提交同一幂等键不会重复推进或重复写审计。
- 并发：`expectedVersion` 过期返回 409 `VERSION_CONFLICT`；应先重新查询概览。
- MCP 工具端点 `POST /mcp` 仅在后端启用 Spring AI 工具开关时存在，直接连后端 8080（前端 Vite 代理只转发 `/api`）；
  详见 `docs/spring-ai-support.md`。

---

## 7. 相关文档

- 启动与部署步骤：`docs/startup-and-deployment-guide.md`
- 运维、监控、备份恢复与故障演练：`docs/deployment-and-operations.md`
- 导出与工作台设计：`docs/export-and-workbench.md`
- API 与错误模型：`docs/web-api.md`
- Spring AI 可选增强：`docs/spring-ai-support.md`
- 外部连接器：`docs/external-connectors.md`
