-- M5 Agent 步骤上下文：原始需求、澄清问答与 PRD 覆盖关系。
-- 三张表都只追加或按标识更新，不覆盖历史版本。

CREATE TABLE throughline.project_brief
(
    project_id      VARCHAR(100) PRIMARY KEY,
    raw_requirement TEXT        NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL
);

CREATE TABLE throughline.clarification_exchange
(
    project_id       VARCHAR(100) NOT NULL,
    exchange_id      VARCHAR(150) NOT NULL,
    question_id      VARCHAR(100) NOT NULL,
    question         TEXT         NOT NULL,
    reason           TEXT,
    options          JSONB        NOT NULL DEFAULT '[]'::jsonb,
    impact           TEXT,
    recommendation   TEXT,
    allows_undecided BOOLEAN      NOT NULL DEFAULT FALSE,
    answer           TEXT,
    answered_by      VARCHAR(100),
    asked_at         TIMESTAMPTZ  NOT NULL,
    answered_at      TIMESTAMPTZ,
    PRIMARY KEY (project_id, exchange_id)
);

CREATE TABLE throughline.prd_coverage
(
    project_id      VARCHAR(100) NOT NULL,
    prd_version     VARCHAR(50)  NOT NULL,
    requirement_id  VARCHAR(100) NOT NULL,
    section_keys    JSONB        NOT NULL DEFAULT '[]'::jsonb,
    PRIMARY KEY (project_id, prd_version, requirement_id)
);
