# PrdLoom（织需）

把多个 Agent 的需求线索，织成一份干净、可追溯的标准 PRD。

从一段原始需求出发，经过需求澄清、需求基线确认、PRD 编写、独立评审和修订复查，最终得到一份符合组织标准模板的 Markdown PRD。

## 文档

- 技术方案：[`docs/multi-agent-prd-workflow-technical-design.md`](docs/multi-agent-prd-workflow-technical-design.md)
- 开发计划：[`docs/development-plan.md`](docs/development-plan.md)（按里程碑推进，一次一个）
- 架构决策记录：[`docs/adr/`](docs/adr/)

## 技术基线

Java 17、Spring Boot 4.2.1、Maven 多模块、PostgreSQL、Flyway、AgentScope 2.0.5、Spring AI 2.1.1（可选增强）。
依赖版本以父 POM 与 BOM 锁定为准，详见 [ADR-0001](docs/adr/ADR-0001-依赖基线.md)。

## 构建

```powershell
$env:JAVA_HOME = "D:\Dev\SDK\jdk\jdk-17.0.2"
mvn -B verify
```

本地开发数据库：`docker compose up -d`（需要 Docker）。自动化测试使用 embedded-postgres，不依赖 Docker。

## 分支与提交

- `main`：稳定分支，只接受里程碑分支合并。
- `milestone/Mx-短名`：里程碑开发分支。
- 提交信息遵循 Conventional Commits；里程碑合并后打 tag `Mx`。

## 当前进度

见开发计划 §6 与 §10。里程碑按顺序推进，每个里程碑完成后等待确认再进入下一个。