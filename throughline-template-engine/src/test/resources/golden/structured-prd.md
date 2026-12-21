# 示例产品 PRD

## 文档信息 {#document_info}

- 模板版本：TPL-v1.0
- 模板哈希：97103ab048c222e1f821335b3d6d6f6beb2044d389459e0563d4cb1c68132dd9
- PRD 版本：PRD-v1.0
- 状态：评审中
- 需求基线版本：REQ-v1.0

## 背景与目标 {#background_goals}

解决线下需求评审效率低的问题。

成功衡量：评审周期缩短 30%。

## 用户与场景 {#users_scenarios}

角色：产品经理、评审员。

核心任务：编写并评审 PRD。

## 范围边界 {#scope}

本期范围：需求澄清到 PRD 导出。

非目标：代码生成。

## 总体方案 {#solution_overview}

工作流引擎控制阶段，Agent 只在阶段内工作。

## 功能需求 {#functional_requirements}

### F-01 用户登录
- 编号：F-01
- 来源：[[S-1]]
- 优先级：P0
- 前置条件：用户已注册
- 主流程：1. 输入账号密码 2. 校验 3. 进入首页
- 规则：连续失败 5 次锁定 15 分钟
- 异常：网络超时提示重试
- 验收：登录成功进入首页
- 依赖：无

### F-02 导出报告
- 编号：F-02
- 来源：[[S-1]]
- 优先级：P1
- 前置条件：已登录
- 主流程：1. 点击导出 2. 生成文件
- 规则：单次最多 10000 行
- 异常：超限提示
- 验收：导出文件可下载
- 依赖：[[F-01]]

## 业务规则与状态 {#business_rules_states}

冻结后的需求基线是 PRD 编写的唯一范围依据。

## 数据与集成 {#data_integrations}

不适用：本期不涉及外部系统

## 非功能要求 {#non_functional}

PRD 导出耗时不超过 5 秒。

## 异常与边界 {#exceptions_boundaries}

Agent 超时由 Worker 重试，超过上限进入失败状态。

## 风险、假设与依赖 {#risks_assumptions}

假设：Codex 与 WorkBuddy 提供稳定接口。

## 未决事项 {#open_questions}

无未决事项。

## 变更记录 {#change_history}

- PRD-v1.0：首次编写
