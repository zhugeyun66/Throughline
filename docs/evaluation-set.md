# 离线评测集与确定性不变量

M11 交付物说明，对应技术方案 §17「非确定性评测」与 §20 验收要点中可演示的质量门禁。
评测集位于 `throughline-app/src/test/resources/evaluation-set/cases.json`，运行器在
`throughline-app/src/test/java/io/throughline/app/evaluation/`。

## 1. 设计原则

- **不比较逐字输出**：不要求模型文案一致，只检查确定性不变量：需求覆盖、未经批准的范围新增、
  评审问题关闭、证据存在、自动修订轮次上限、导出干净度与可追溯版本信息。
- **样例数据可脱敏**：当前 4 个案例是依据历史需求模式构造的代表性夹具（非真实客户数据）；
  接入真实历史需求前必须脱敏并保留授权记录。
- **离线可重复**：纯 Java 确定性检查，不依赖外部模型或网络；`mvn -B verify` 自动执行。
- **报告留档**：每次运行输出 `throughline-app/target/evaluation-report.json`，CI 作为构建产物上传。

## 2. 案例格式

```json
[
  {
    "caseId": "login-lockout",
    "title": "账号登录失败锁定与超时重试",
    "requirements": [
      {"id": "F-1", "kind": "FUNCTIONAL", "confirmed": true, "statement": "..."}
    ],
    "prdMarkdown": "# 标题\n\n## 功能需求 {#functional_requirements}\n### F-01 ...",
    "coverage": {"F-1": ["functional_requirements"]},
    "findings": [{"id": "R-1", "severity": "MAJOR", "status": "RESOLVED", "evidence": "PRD F-01 异常分支"}],
    "decisions": [{"id": "D-1", "type": "BASELINE_CHANGE", "status": "APPROVED"}],
    "autoRevisionRounds": 1
  }
]
```

## 3. 不变量与指标

| 指标 | 判定 | 说明 |
| --- | --- | --- |
| 需求覆盖率 | 必须 = 1.0 | 每条 `USER_CONFIRMED` 功能需求在覆盖关系中至少关联一个真实存在的 PRD 章节 |
| 未经批准的范围新增 | 必须 = 0 | PRD 中每个功能条目编号必须能对应冻结需求（`F-01` 与 `F-1` 归一化比较） |
| 评审问题关闭率 | 必须 = 1.0 | `RESOLVED` / `WITHDRAWN` 占比；不得存在未关闭 `BLOCKER`/`MAJOR` |
| 证据完整度 | 必须 = 1.0 | `BLOCKER`/`MAJOR` 评审问题必须带非空 PRD 依据 |
| 高权限决策 | 不得存在 `PENDING` 的基线变更 / 范围新增 / 风险接受 | 必须由用户明确批准或拒绝 |
| 自动修订轮次 | ≤ 3 | 自动循环上限 |
| 导出干净度 | 清洗后无 `<script`、`<!--`、`onclick=`、`javascript:`、残留 HTML 标签 | 验证允许列表导出器 |
| 可追溯性 | 导出文件包含 PRD 版本、需求基线版本、模板版本、导出时间、内容 SHA-256 | 版本可追溯 |

## 4. 运行

```bash
mvn -B -pl throughline-app -am test -Dtest=EvaluationSetTest -Dsurefire.failIfNoSpecifiedTests=false
# 或随完整构建执行
mvn -B verify
```

报告示例字段：`cases`、`passed`、`failed`、`minRequirementCoverageRate`、`totalUnapprovedScopeAdditions`、
`minFindingClosureRate`、`totalOpenBlockerOrMajor`、`maxAutoRevisionRounds`。

## 5. 扩展真实历史需求

1. 对历史需求做脱敏（去除客户名称、联系方式、账号与业务敏感数值），按案例格式保存到 `cases.json` 或新资源文件。
2. 新增案例在 `EvaluationSetTest` 中断言通过；阈值（覆盖率、关闭率、证据完整度）不得为通过而放宽，问题应回到产品/评审流程解决。
3. 后续可接入真实 Agent 回放结果（同一案例输入产出 PRD 与评审记录）再跑同一套不变量，评估模型/提示词变更的回归影响；
   评测运行不得写入正式产物或推进真实工作流。
