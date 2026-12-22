# Throughline（主线）

覆盖需求、设计、开发、测试、运维部署的多 Agent 研发协作平台：让一条主线从原始需求贯穿到上线。

当前实现范围以 [开发计划](docs/development-plan.md) 为准。计划按里程碑推进，一次一个。

## 文档

- 技术方案：[`docs/multi-agent-prd-workflow-technical-design.md`](docs/multi-agent-prd-workflow-technical-design.md)
- 开发计划：[`docs/development-plan.md`](docs/development-plan.md)
- 状态迁移表：[`docs/state-machine.md`](docs/state-machine.md)
- PRD Markdown 约定：[`docs/prd-markdown-conventions.md`](docs/prd-markdown-conventions.md)
- Agent 端口与输出契约：[`docs/agent-contracts.md`](docs/agent-contracts.md)
- Agent 上下文存储与会话隔离：[`docs/agent-context-store.md`](docs/agent-context-store.md)
- Web API、权限骨架与事件流：[`docs/web-api.md`](docs/web-api.md)
- 外部 Agent 连接器：[`docs/external-connectors.md`](docs/external-connectors.md)
- 导出与三栏工作台：[`docs/export-and-workbench.md`](docs/export-and-workbench.md)
- Spring AI 可选增强：[`docs/spring-ai-support.md`](docs/spring-ai-support.md)
- 启动与部署流程：[`docs/startup-and-deployment-guide.md`](docs/startup-and-deployment-guide.md)
- 三栏工作台操作说明手册（含界面截图）：[Markdown](docs/operation-manual.md) / [HTML 版（点击放大）](docs/operation-manual.html)
- 部署与运维手册：[`docs/deployment-and-operations.md`](docs/deployment-and-operations.md)
- 离线评测集：[`docs/evaluation-set.md`](docs/evaluation-set.md)
- 架构决策记录：[`docs/adr/`](docs/adr/)

## 技术基线

Java 17、Spring Boot 4.2.1、Maven 多模块、PostgreSQL、Flyway、AgentScope 2.0.5、Spring AI 2.1.1（可选增强）。
依赖版本以父 POM 与 BOM 锁定为准，详见 [ADR-0001](docs/adr/ADR-0001-依赖基线.md)。

## 快速启动

完整步骤（数据库创建、表初始化、本地启动、生产部署与回滚）见
[`docs/startup-and-deployment-guide.md`](docs/startup-and-deployment-guide.md)。

```bash
# 0. 本地配置：编辑仓库根目录 .env（数据库连接/端口/成员；模板见 .env.example，已被 Git 忽略）

# 1. 本地数据库（Docker，pgvector/pgvector:pg17，自动建库/ schema / vector 扩展）
docker compose up -d

# 2. 本地启动后端（application.yml 已通过 spring.config.import 尝试读取工作目录/上级目录的 .env；
#    Windows 也可运行 .\scripts\start-local.ps1；首次启动自动执行 Flyway 建表）
java -jar throughline-app/target/throughline-app-0.1.0-SNAPSHOT-exec.jar

# 3. 开发模式启动三栏工作台（http://localhost:5173，/api 代理到 8080）
cd throughline-workbench && npm install && npm run dev
```

## 构建

```powershell
$env:JAVA_HOME = "D:\Dev\SDK\jdk\jdk-17.0.2"
mvn -B verify
```

本地开发数据库：`docker compose up -d`（需要 Docker）。自动化测试使用 embedded-postgres，不依赖 Docker。

## 前端工作台

`throughline-workbench/` 是 React + TypeScript + Vite 三栏工作台，开发时将 `/api` 代理到 `http://localhost:8080`：

```bash
cd throughline-workbench
npm install
npm run dev
npm test
```

详见 [`docs/export-and-workbench.md`](docs/export-and-workbench.md)。

## 分支与提交

- `main`：稳定分支，只接受里程碑分支合并。
- `milestone/Mx-短名`：里程碑开发分支。
- 提交信息遵循 Conventional Commits；里程碑合并后打 tag `Mx`。

## 远程仓库

`origin` → https://github.com/zhugeyun66/Throughline.git

## 当前进度

见开发计划 §6 与 §10。里程碑按顺序推进，每个里程碑完成后等待确认再进入下一个。