# 启动操作流程与部署流程

本文给出从零到可访问的完整操作步骤：**数据库创建 → 表初始化 → 本地启动 → 生产部署 → 验证 → 升级/回滚**。
运维指标、备份恢复与故障演练的细节见 [`deployment-and-operations.md`](deployment-and-operations.md)。

相关脚本与模板：

| 路径 | 用途 |
| --- | --- |
| `.env` / `.env.example` | 本地运行配置（数据库连接、端口、成员身份等）；`.env` 已被 `.gitignore` 忽略，填写真实参数，`.env.example` 为模板 |
| `scripts/db/00-create-role-and-database.sql` | 在已有 PostgreSQL 上创建应用账号与业务数据库 |
| `scripts/db/01-init-schema-and-extensions.sql` | 连接目标库，创建 schema 与 pgvector 扩展 |
| `scripts/db/02-verify-schema.sql` | 首次启动后核对 Flyway 迁移记录与表清单 |
| `scripts/start-local.ps1` | Windows 本地一键构建并启动后端（自动注入演示成员身份） |
| `scripts/package-release.sh` | 构建并收集发布物（jar + 工作台静态文件 + 部署模板） |
| `deploy/systemd/throughline.service` | Linux systemd 服务模板 |
| `deploy/nginx/throughline.conf` | Nginx 静态站点与反向代理模板 |
| `deploy/throughline.env.example` | 生产环境变量模板（不含真实密钥） |
| `docker-compose.yml` + `docker/postgres/init/` | 本地开发数据库（pgvector 镜像 + 初始化脚本） |

---

## 一、启动操作流程（本地 / 首次运行）

### 1. 环境准备

| 组件 | 版本要求 | 用途 |
| --- | --- | --- |
| JDK | 17（`--release 17`；本机示例 `D:\Dev\SDK\jdk\jdk-17.0.2`） | 构建与运行后端 |
| Maven | 3.9+ | 构建多模块单体 |
| Node.js | 22 + npm | 构建三栏工作台 |
| PostgreSQL | 17（推荐 `pgvector/pgvector:pg17` 镜像） | 业务库 + Agent 运行上下文库 |
| psql / Docker | 可选 | 手工建库或一键本地数据库 |

> JDK 17 是本项目编译基线；更高版本 JDK 可能构建失败，请显式设置 `JAVA_HOME`。

### 2. 创建数据库

#### 方式 A：Docker Compose 一键创建（推荐本地）

```bash
docker compose up -d
docker compose ps              # 等待 postgres 状态为 healthy
```

`docker-compose.yml` 使用 `pgvector/pgvector:pg17`，首次创建数据卷时由 `docker/postgres/init/01-schemas.sql` 自动完成：

- 数据库 `throughline`、账号 `throughline / throughline`；
- `CREATE SCHEMA IF NOT EXISTS throughline;`
- `CREATE EXTENSION IF NOT EXISTS vector;`

> 初始化脚本只在**数据卷首次创建**时执行。若此前已有旧数据卷，`docker compose down -v` 可重建（会清空本地数据，确认后再执行）。

#### 方式 B：已有 PostgreSQL 服务器手工创建

适用于已有 DBA 管理的 PostgreSQL（pgvector 扩展可选；未启用 Spring AI RAG 时不需要）。

**B1. 创建应用账号与业务数据库**（管理员账号执行，例如 `postgres`）：

```bash
psql -h <db-host> -p 5432 -U <admin-user> -d postgres \
  -v ON_ERROR_STOP=1 \
  -v app_user=throughline \
  -v app_password='<强密码>' \
  -v db_name=throughline \
  -f scripts/db/00-create-role-and-database.sql
```

脚本会幂等创建 `throughline` 角色（已存在则同步密码）和 `throughline` 数据库（owner 为应用账号，已存在则跳过）。
如果已有可用账号（例如 `ytk`）并希望复用它，可跳过建角色，只执行：

```sql
CREATE DATABASE throughline OWNER ytk ENCODING 'UTF8';
```

**B2. 在目标数据库创建 schema 与扩展**（数据库 owner 或应用账号执行）：

```bash
psql -h <db-host> -p 5432 -U <app-user> -d throughline \
  -v ON_ERROR_STOP=1 \
  -f scripts/db/01-init-schema-and-extensions.sql
```

脚本内容等价于：

```sql
CREATE SCHEMA IF NOT EXISTS throughline;
CREATE SCHEMA IF NOT EXISTS agentscope_runtime;
CREATE EXTENSION IF NOT EXISTS vector SCHEMA public;   -- pgvector；需扩展已安装且账号有权限
```

说明：

- 业务表**不在本脚本创建**，统一由应用首次启动时 Flyway 自动初始化（见下一节）。
- 应用账号必须是数据库 owner（或至少具备在目标数据库创建 schema/表的权限），否则 Flyway 无法创建 `throughline` / `agentscope_runtime` schema。
- `CREATE EXTENSION vector` 通常需要超级用户/DBA 权限；如当前账号无权限：让 DBA 执行 `CREATE EXTENSION IF NOT EXISTS vector;`，或关闭 Spring AI RAG（默认关闭）先不安装。
- 远程数据库建好后，把应用连接信息通过环境变量传入（不要提交到 Git）：

```bash
export THROUGHLINE_DB_URL='jdbc:postgresql://<db-host>:5432/throughline'
export THROUGHLINE_DB_USER='<app-user>'
export THROUGHLINE_DB_PASSWORD='<强密码>'
```

Windows PowerShell：

```powershell
$env:THROUGHLINE_DB_URL = 'jdbc:postgresql://<db-host>:5432/throughline'
$env:THROUGHLINE_DB_USER = '<app-user>'
$env:THROUGHLINE_DB_PASSWORD = '<强密码>'
```

### 3. 表初始化

#### 推荐方式：应用首次启动自动迁移

后端默认配置：

```yaml
spring:
  flyway:
    enabled: true
    schemas: throughline
    default-schema: throughline
    create-schemas: true
```

首次启动（或任何版本升级启动）时，Flyway 会自动完成两张 schema 的建表与版本记录，无需手工执行 DDL：

| 位置 | Flyway 迁移 | 内容 |
| --- | --- | --- |
| 业务库 `throughline`（`throughline-app` + `throughline-persistence` 提供） | `V1__baseline.sql` | `platform_bootstrap` 启动标记表 |
| | `V2__business_schema.sql` | 工作流实例/事件、产物/修订、需求基线与条目、评审问题、专家咨询、决策、Agent 运行、Outbox |
| | `V3__agent_step_context.sql` | 原始需求、澄清问答、PRD 覆盖关系 |
| | `V4__audit_log.sql` | 高权限动作审计表 |
| | `V5__ai_knowledge_and_tool_audit.sql` | 知识文档/切片、MCP 工具调用审计 |
| | `V6__production_indexes.sql` | 生产查询索引 |
| 上下文库 `agentscope_runtime`（`throughline-agent-context-store` 提供） | `V1__agent_context.sql` | `agent_session`、`agent_context_entry`、`agent_checkpoint` |
| | `V2__context_retention_indexes.sql` | 上下文归档/保留索引 |

启动日志中应出现 `Migrating schema "throughline"` 与 `Migrating schema "agentscope_runtime"` 相关记录。
上下文库默认与业务库共用数据源配置（`THROUGHLINE_AGENT_CONTEXT_DB_URL` 等未设置时复用 `THROUGHLINE_DB_*`）。

#### 初始化结果验证

首次启动成功后，执行校验脚本：

```bash
psql -h <db-host> -p 5432 -U <app-user> -d throughline \
  -v ON_ERROR_STOP=1 \
  -f scripts/db/02-verify-schema.sql
```

预期结果：

- `throughline.flyway_schema_history`：`V1`–`V6` 共 6 条，`success = t`；
- `agentscope_runtime.flyway_schema_history`：`V1`、`V2` 共 2 条，`success = t`；
- `throughline` schema 下共 20 张表（19 张业务/运维表 + `flyway_schema_history`）：
  `platform_bootstrap`、`workflow_instance`、`workflow_event`、`artifact`、`artifact_revision`、
  `requirement_baseline`、`requirement_item`、`review_finding`、`expert_consultation`、`decision`、
  `agent_run`、`outbox_event`、`project_brief`、`clarification_exchange`、`prd_coverage`、`audit_log`、
  `knowledge_document`、`knowledge_chunk`、`tool_call_audit`、`flyway_schema_history`；
- `agentscope_runtime` schema 下至少包含 `agent_session`、`agent_context_entry`、`agent_checkpoint`
  （启用 AgentScope 运行时后还会出现 `agentscope_sessions` 状态表）；
- `throughline.platform_bootstrap` 存在 `milestone = M0`；
- 启用知识 RAG 时，`pg_extension` 中存在 `vector`。

> 不要手工创建业务表或修改 `flyway_schema_history`，否则 Flyway 校验会失败。
> 若迁移中断/失败，先看启动日志定位失败 SQL，修复环境（权限、版本、扩展）后重启应用重试；必要时在开发环境清库重建。

### 4. 配置 `.env`（本地配置参数）

仓库根目录的 `.env` 用于填写本机运行参数，已被 `.gitignore` 忽略（不会提交）；模板为 `.env.example`：

```bash
cp .env.example .env   # 首次使用；仓库中通常已存在本地 .env，直接编辑即可
```

主要参数：

| 变量 | 说明 | 示例 |
| --- | --- | --- |
| `THROUGHLINE_DB_URL` | JDBC 连接串 | `jdbc:postgresql://<db-host>:5432/throughline` |
| `THROUGHLINE_DB_USER` / `THROUGHLINE_DB_PASSWORD` | 数据库账号与密码 | `throughline` / `<强密码>` |
| `THROUGHLINE_AGENT_CONTEXT_DB_URL` / `_USER` / `_PASSWORD` | 上下文库独立实例时填写；默认复用业务库 | 可选 |
| `THROUGHLINE_PORT` | HTTP 端口 | `8080` |
| `THROUGHLINE_HANDOFF_ROOT` | 半自动交接包目录 | `./handoff` |
| `THROUGHLINE_SECURITY_MEMBERS_0_*` / `_1_*` | 首版权限骨架成员（项目、操作人、角色） | `project-1` / `owner-1` / `PRODUCT_DECISION_MAKER` |
| `THROUGHLINE_OBSERVABILITY_ENABLED` | 是否启用链路/限流/指标过滤器 | `true` |
| `THROUGHLINE_AI_ENABLED` | Spring AI 可选增强总开关 | `false` |
| `THROUGHLINE_DEMO_ENABLED` | 本地演示模式：用可回放 Fake Agent 充当四个角色，无需 Codex/WorkBuddy 连接器即可跑通澄清→冻结→评审→导出 | 本地 `true`；**生产必须 `false`** |
| `THROUGHLINE_WORKER_ENABLED` | Outbox 定时消费器（自动推进待处理 Agent 任务）；仅当存在 Agent 执行器时生效 | 本地演示 `true`；生产按部署形态显式开启 |

> **本地没有真实连接器时**：必须同时设置 `THROUGHLINE_DEMO_ENABLED=true` 与 `THROUGHLINE_WORKER_ENABLED=true`，否则创建的工作流会停在 `REQUIREMENT_CLARIFYING`（Outbox 里有待处理任务但没有角色 Agent 与消费者），且 SSE 订阅看起来像"一直连接事件流中…"。两项修改后需重启后端。
>
> 测试上下文会自动忽略本地 `.env`（`throughline.dotenv.enabled=false`），不受本机开关影响。

生效方式与优先级：

- 应用内置 `DotEnvEnvironmentPostProcessor` 按 UTF-8 读取当前工作目录或上级目录的 `.env`（支持中文项目名/操作人，无需额外配置）；IDE 直接运行 `ThroughlineApplication` 或 `java -jar` 均生效；
- `scripts/start-local.ps1` 也会读取 `.env` 并注入进程环境变量（不会打印变量值）；
- 优先级：脚本命令行参数（如 `-DbUrl`） > 当前终端环境变量 / 系统属性 > `.env` > `application.yml` 默认值；
- 若终端里已经 `export`/`$env:` 了同名变量，会覆盖 `.env`，需要先清理该变量；
- 生产服务器使用 `/etc/throughline/throughline.env`（见 `deploy/throughline.env.example`），与本地 `.env` 分开管理。

### 5. 构建与启动后端

#### 方式 A：Windows 一键脚本

```powershell
# 自动读取根目录 .env（数据库、端口、成员配置）
.\scripts\start-local.ps1

# 也可用命令行参数临时覆盖 .env（优先级最高）
.\scripts\start-local.ps1 -SkipBuild -DbUrl 'jdbc:postgresql://<db-host>:5432/throughline' `
  -DbUser '<app-user>' -DbPassword '<强密码>' -Port 8080
```

脚本行为：

1. 读取仓库根目录 `.env`（可用 `-EnvFile` 指定其它路径），写入当前进程环境变量；
2. 若 `throughline-app/target/throughline-app-0.1.0-SNAPSHOT-exec.jar` 不存在（或未加 `-SkipBuild`），执行
   `mvn -B -DskipTests package`（本地快速启动；正式验收请用 `mvn -B verify`）；
3. 注入演示成员身份（默认 `project-1` 下 `owner-1` 产品决策人、`member-1` 项目成员，可用 `.env` 或参数覆盖）；
4. 前台启动后端并打印访问地址与控制台日志，`Ctrl+C` 停止。

> 脚本以本地文件方式运行，系统 PowerShell 执行策略若拦截，可先执行
> `Set-ExecutionPolicy -Scope Process Bypass`（仅当前窗口生效）。

#### 方式 B：手工命令（Windows / Linux / Git Bash 通用）

```bash
# 1) 构建（本地启动可跳过测试；验收请去掉 -DskipTests）
mvn -B -DskipTests package

# 2) 数据库连接（示例，按实际替换；也可直接使用环境变量）
export THROUGHLINE_DB_URL='jdbc:postgresql://<db-host>:5432/throughline'
export THROUGHLINE_DB_USER='<app-user>'
export THROUGHLINE_DB_PASSWORD='<强密码>'

# 3) 启动（成员配置是首版权限骨架，未配置的成员会被拒绝访问）
java -Dfile.encoding=UTF-8 -jar throughline-app/target/throughline-app-0.1.0-SNAPSHOT-exec.jar \
  '--throughline.security.members[0].project=project-1' \
  '--throughline.security.members[0].actor=owner-1' \
  '--throughline.security.members[0].role=PRODUCT_DECISION_MAKER' \
  '--throughline.security.members[1].project=project-1' \
  '--throughline.security.members[1].actor=member-1' \
  '--throughline.security.members[1].role=PROJECT_MEMBER'
```

PowerShell 等价写法：

```powershell
java -Dfile.encoding=UTF-8 -jar throughline-app\target\throughline-app-0.1.0-SNAPSHOT-exec.jar `
  '--throughline.security.members[0].project=project-1' `
  '--throughline.security.members[0].actor=owner-1' `
  '--throughline.security.members[0].role=PRODUCT_DECISION_MAKER' `
  '--throughline.security.members[1].project=project-1' `
  '--throughline.security.members[1].actor=member-1' `
  '--throughline.security.members[1].role=PROJECT_MEMBER'
```

> 成员也可以用环境变量注入：`THROUGHLINE_SECURITY_MEMBERS_0_PROJECT=project-1`、
> `THROUGHLINE_SECURITY_MEMBERS_0_ACTOR=owner-1`、`THROUGHLINE_SECURITY_MEMBERS_0_ROLE=PRODUCT_DECISION_MAKER` 等。
> 请勿把真实数据库密码写入受版本控制的 `application.yml`；本机 `application.yml` 若已临时写死连接信息，
> 提交前请还原为 `${THROUGHLINE_DB_URL:...}` 占位形式，或改用环境变量覆盖。

### 6. 启动前端工作台（开发模式）

```bash
cd throughline-workbench
npm install
npm run dev
```

浏览器访问 `http://localhost:5173`；`/api` 请求由 Vite 代理到 `http://localhost:8080`。
页面左上角可填写项目 ID / 操作人 / 角色与工作流 ID，或直接新建工作流（默认演示身份为 `owner-1` / `PRODUCT_DECISION_MAKER`、项目 `project-1`）。

> 自动化执行链默认关闭 Codex / WorkBuddy 连接器：创建工作流后任务会留在 Outbox 等待，
> 需启用连接器（`throughline.codex.enabled` / `throughline.workbuddy.enabled` 及 endpoint/transport 配置）
> 或使用 Fake 适配器（自动化测试场景）来推进 Agent 步骤。默认情况下可验证创建、查询、健康与权限行为。

### 7. 启动后的验证

```bash
# 健康检查（期望 {"status":"UP"}）
curl -s http://localhost:8080/actuator/health

# 指标暴露（期望包含 throughline_workflows 等）
curl -s http://localhost:8080/actuator/prometheus | grep throughline_workflows | head

# 带身份创建一个工作流（期望 201，记录返回的 workflowId；同时响应头带 X-Trace-Id）
curl -i -s -X POST http://localhost:8080/api/projects/project-1/workflows \
  -H 'Content-Type: application/json' \
  -H 'X-Actor-Id: owner-1' \
  -H 'X-Actor-Role: PRODUCT_DECISION_MAKER' \
  -d '{"templateVersion":"TPL-v1.0","rawRequirement":"登录闭环演示需求","idempotencyKey":"smoke-1"}'

# 查询概览（替换 <workflowId>）
curl -s http://localhost:8080/api/workflows/<workflowId>
```

---

## 二、部署流程（生产 / 服务器）

### 1. 推荐部署拓扑

```
浏览器 ──HTTPS─▶ Nginx（80/443）
                  ├── /            → /opt/throughline/workbench 静态工作台
                  ├── /api/        → 127.0.0.1:8080（REST + SSE，关闭代理缓冲）
                  ├── /mcp         → 127.0.0.1:8080（可选；仅在启用 AI tools 时需要）
                  └── /actuator/health → 127.0.0.1:8080（其余 actuator 仅本机访问）
                      │
                      ▼
          throughline-app.jar（systemd 服务，JDK 17，端口 8080）
                      │
                      ▼
          PostgreSQL 17（+ pgvector 扩展；仅允许应用服务器访问）
```

### 2. 打包发布物（构建机执行）

```bash
# 完整校验并打包（后端 mvn verify + 前端 npm test/build）
./scripts/package-release.sh

# 已单独跑过验证、只需快速打包时
SKIP_TESTS=1 ./scripts/package-release.sh
```

产物位于 `build/release/` 与 `build/throughline-release-<时间戳>.tar.gz`：

```
throughline-app.jar        # Spring Boot 可执行单体 jar
workbench/                 # 三栏工作台静态文件（index.html + assets/）
db/                        # 数据库初始化与校验 SQL
deploy/                    # systemd / nginx / env 模板
```

### 3. 服务器与目录准备（Linux 为主，Windows 见第 9 节）

```bash
# JDK 17、Nginx、PostgreSQL 客户端 psql 由运维预装；创建运行用户与目录
sudo useradd --system --home /opt/throughline --shell /usr/sbin/nologin throughline || true
sudo mkdir -p /opt/throughline/app /opt/throughline/workbench /var/lib/throughline/handoff /etc/throughline
sudo chown -R throughline:throughline /opt/throughline /var/lib/throughline
```

### 4. 生产数据库创建与表初始化

1. 由 DBA 在目标 PostgreSQL 服务器执行建库脚本（或在已有账号下创建 `throughline` 库）：
   ```bash
   psql -h <db-host> -p 5432 -U <admin-user> -d postgres \
     -v ON_ERROR_STOP=1 -v app_user=throughline -v app_password='<强密码>' -v db_name=throughline \
     -f build/release/db/00-create-role-and-database.sql
   psql -h <db-host> -p 5432 -U throughline -d throughline \
     -v ON_ERROR_STOP=1 -f build/release/db/01-init-schema-and-extensions.sql
   ```
   建议限制数据库安全组/防火墙只允许应用服务器访问；连接串按需加 `?sslmode=require`。
2. **表初始化不在部署机上手工执行**：首次启动应用时由 Flyway 自动创建全部表（V1–V6、上下文 V1–V2），
   随后执行 `psql ... -f build/release/db/02-verify-schema.sql` 核对（预期同“一、3”）。

### 5. 上传发布物与安装配置

```bash
# 上传发布包（示例）
scp build/throughline-release-*.tar.gz <deploy-user>@<server>:/tmp/
ssh <deploy-user>@<server> 'sudo mkdir -p /tmp/throughline-release && sudo tar -xzf /tmp/throughline-release-*.tar.gz -C /tmp/throughline-release'

# 安装 jar、工作台与配置模板（在服务器上执行）
sudo cp /tmp/throughline-release/throughline-app.jar /opt/throughline/app/throughline-app.jar
sudo rsync -a --delete /tmp/throughline-release/workbench/ /opt/throughline/workbench/
sudo cp /tmp/throughline-release/deploy/systemd/throughline.service /etc/systemd/system/throughline.service
sudo cp /tmp/throughline-release/deploy/nginx/throughline.conf /etc/nginx/conf.d/throughline.conf
sudo cp /tmp/throughline-release/deploy/throughline.env.example /etc/throughline/throughline.env
sudo chown -R throughline:throughline /opt/throughline
sudo chmod 600 /etc/throughline/throughline.env
```

编辑 `/etc/throughline/throughline.env`（文件权限 600，不入 Git）：

- `THROUGHLINE_DB_URL` / `THROUGHLINE_DB_USER` / `THROUGHLINE_DB_PASSWORD`：生产数据库连接；
- `THROUGHLINE_HANDOFF_ROOT=/var/lib/throughline/handoff`；
- `THROUGHLINE_SECURITY_MEMBERS_*`：生产成员/角色（或后续接企业 SSO/OIDC）；
- `THROUGHLINE_PORT=8080`；Spring AI 相关开关保持 `false`，除非已提供模型 Bean 与 pgvector。

### 6. 启动服务

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now throughline
sudo systemctl status throughline --no-pager
sudo journalctl -u throughline -f        # 观察 Flyway Migrating schema 与启动完成日志
```

服务日志中确认：Tomcat 监听 8080、`Migrating schema "throughline"`、`Migrating schema "agentscope_runtime"`、无异常退出。

### 7. 配置 Nginx 与 TLS

```bash
sudo nginx -t
sudo systemctl reload nginx
# 生产建议用 certbot 或云证书配置 443 TLS，并把 80 跳转到 HTTPS
```

- 安全组/防火墙仅开放 80/443；8080 仅本机/内网；5432 仅应用服务器可访问。
- Nginx 配置已关闭 `/api/` 代理缓冲并设置 3600s 读超时以支持 SSE 长连接；`/actuator/prometheus` 不对外暴露，
  Prometheus 在服务器本机抓取 `http://127.0.0.1:8080/actuator/prometheus` 或用内网 ACL。

### 8. 部署后验证

```bash
# 1) 健康与指标（服务器本机）
curl -s http://127.0.0.1:8080/actuator/health
curl -s http://127.0.0.1:8080/actuator/prometheus | grep -E 'throughline_workflows|throughline_sse_subscribers'

# 2) 表初始化核对
psql -h <db-host> -p 5432 -U throughline -d throughline -f /tmp/throughline-release/db/02-verify-schema.sql

# 3) 外部入口：工作台页面与 trace 头
curl -I http://<server>/                         # 200，Nginx 返回工作台 index
curl -sI http://<server>/api/workflows/00000000-0000-0000-0000-000000000000 | grep -i x-trace-id

# 4) 冒烟创建（预期 201）
curl -s -X POST http://<server>/api/projects/project-1/workflows \
  -H 'Content-Type: application/json' -H 'X-Actor-Id: owner-1' -H 'X-Actor-Role: PRODUCT_DECISION_MAKER' \
  -d '{"templateVersion":"TPL-v1.0","rawRequirement":"部署冒烟","idempotencyKey":"deploy-smoke-1"}'
```

如启用了 Spring AI MCP 工具网关（`throughline.ai.enabled=true` 且 `throughline.ai.tools.enabled=true`），再验证：
`curl -s -X POST http://<server>/mcp -H 'Content-Type: application/json' -H 'X-Actor-Id: member-1' -H 'X-Actor-Role: PROJECT_MEMBER' -H 'X-Project-Id: project-1' -d '{"jsonrpc":"2.0","id":1,"method":"tools/list"}'`。

### 9. Windows Server 部署要点（可选）

- 安装 JDK 17、Node.js 22（仅构建需要）、Nginx for Windows 或 IIS 反向代理；
- 以专用低权限账号运行：使用 `scripts/start-local.ps1 -SkipBuild` 或在 NSSM/WinSW 中注册
  `java -Dfile.encoding=UTF-8 -jar C:\throughline\app\throughline-app.jar` 为 Windows 服务；
- 环境变量通过服务配置或系统环境变量提供，**不要把数据库密码写进仓库文件**；
- 防火墙只开放 80/443，8080 仅本机；数据库建库/初始化步骤与 Linux 相同（psql 在任意机器执行即可）。

### 10. 升级与回滚

```bash
# 升级前
pg_dump -Fc -h <db-host> -U throughline -d throughline -f throughline-$(date +%F).dump
sudo cp /opt/throughline/app/throughline-app.jar /opt/throughline/app/throughline-app.jar.prev
sudo cp -r /opt/throughline/workbench /opt/throughline/workbench.prev

# 部署新发布物（同第 5 步）；重启服务
sudo systemctl restart throughline
sudo journalctl -u throughline -n 200 --no-pager
# 按第 8 步验证；新迁移均为增量（V1–V6 / 上下文 V1–V2），首次启动自动应用

# 回滚：先停服务，恢复旧 jar 与工作台，再启动
sudo systemctl stop throughline
sudo cp /opt/throughline/app/throughline-app.jar.prev /opt/throughline/app/throughline-app.jar
sudo systemctl start throughline
```

- 不要手工删除/修改 `flyway_schema_history`；若新版本带来不可回退的数据库变更，按备份恢复计划执行（见运维手册 §3）。
- 回滚前先确认旧版本能否兼容当前已迁移的 schema（本项目迁移为增量式，一般可兼容）。

### 11. 常见问题速查

| 现象 | 原因与处理 |
| --- | --- |
| 启动报 `password authentication failed` / 连接拒绝 | 检查 `THROUGHLINE_DB_*` 与数据库监听/安全组；远程实例需允许应用服务器 IP |
| Flyway `permission denied for schema public` 或无法建 schema | 应用账号需为数据库 owner（或有 CREATE 权限）；按 §一.2 重新授权/建库 |
| `extension "vector" is not available` | 数据库未安装 pgvector；安装扩展或由 DBA 执行 `CREATE EXTENSION vector`；仅启用 AI RAG 才需要 |
| `Validate failed: Migration checksum mismatch` | 已发布迁移文件被修改；恢复原始迁移文件，新增修复迁移而不是改旧文件 |
| 创建/操作工作流返回 403 `PERMISSION_DENIED` | 当前 `X-Actor-Id` 未配置到 `throughline.security.members`（默认拒绝） |
| 工作流停在 `REQUIREMENT_CLARIFYING` 无进展 | 连接器未启用或无 Worker 处理（默认 Outbox 任务等待）；配置 Codex/WorkBuddy 连接器或启用测试 Fake |
| 429 `RATE_LIMITED` | 触发 `/api/**` 滑动窗口限流（默认 300 次/60 秒；prod profile 120）；调整 `throughline.observability.rate-limit.*` |
| 工作台刷新 404 / 空白 | Nginx 未配置 `try_files $uri $uri/ /index.html`，或静态目录权限/路径不对 |
| SSE 几分钟断开或延迟 | 代理未关闭缓冲或读超时过短；使用模板配置（`proxy_buffering off; proxy_read_timeout 3600s;`） |
| 修改 `.env` 后配置没生效 | `.env` 仅在应用启动时读取，修改后需重启后端；或当前终端/启动参数存在同名环境变量/命令行参数（优先级更高）；或工作目录及其上级目录找不到 `.env`；或 `application.yml` 被写死为字面量配置 |
