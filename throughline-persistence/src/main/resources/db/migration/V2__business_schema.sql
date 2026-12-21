-- M4 业务 schema：工作流、事件、产物、需求、评审、专家咨询、决策、AgentRun 与 Outbox。
-- 结构化快照使用 JSONB，查询与门禁需要的字段单独建列。

CREATE SCHEMA IF NOT EXISTS agentscope_runtime;

CREATE TABLE throughline.workflow_instance
(
    id                        UUID PRIMARY KEY,
    project_id                VARCHAR(100) NOT NULL,
    template_version          VARCHAR(50)  NOT NULL,
    state                     VARCHAR(40)  NOT NULL,
    version                   BIGINT       NOT NULL,
    row_version               BIGINT       NOT NULL DEFAULT 0,
    auto_revision_rounds      INT          NOT NULL,
    auto_consultations        INT          NOT NULL,
    on_demand_consultations   INT          NOT NULL,
    draft_fix_attempts        INT          NOT NULL,
    revision_fix_attempts     INT          NOT NULL,
    automatic_failure_retries INT          NOT NULL,
    bound_baseline_version    VARCHAR(50),
    failed_from_state         VARCHAR(40),
    failure_code              VARCHAR(100),
    failure_message           TEXT,
    cancel_reason             TEXT,
    exported_prd_version      VARCHAR(50),
    last_idempotency_key      VARCHAR(200),
    last_event_sequence       BIGINT       NOT NULL,
    created_at                TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at                TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_workflow_instance_project ON throughline.workflow_instance (project_id);

CREATE TABLE throughline.workflow_event
(
    id                   BIGSERIAL PRIMARY KEY,
    workflow_id          UUID         NOT NULL REFERENCES throughline.workflow_instance (id),
    sequence             BIGINT       NOT NULL,
    event_type           VARCHAR(40)  NOT NULL,
    from_state           VARCHAR(40),
    to_state             VARCHAR(40)  NOT NULL,
    command              VARCHAR(60),
    actor                VARCHAR(40)  NOT NULL,
    idempotency_key      VARCHAR(200) NOT NULL,
    reason               TEXT,
    manual_override_code VARCHAR(80),
    version_after        BIGINT       NOT NULL,
    occurred_at          TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_workflow_event_sequence UNIQUE (workflow_id, sequence)
);

CREATE TABLE throughline.artifact
(
    id         UUID PRIMARY KEY,
    project_id VARCHAR(100) NOT NULL,
    type       VARCHAR(40)  NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_artifact_project_type UNIQUE (project_id, type)
);

CREATE TABLE throughline.artifact_revision
(
    id             UUID PRIMARY KEY,
    artifact_id    UUID         NOT NULL REFERENCES throughline.artifact (id),
    version        VARCHAR(50)  NOT NULL,
    content        TEXT         NOT NULL,
    sha256         CHAR(64)     NOT NULL,
    input_versions JSONB        NOT NULL DEFAULT '{}'::jsonb,
    author         VARCHAR(50)  NOT NULL,
    change_reason  TEXT,
    created_at     TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_artifact_revision_version UNIQUE (artifact_id, version)
);

CREATE TABLE throughline.requirement_baseline
(
    project_id VARCHAR(100) NOT NULL,
    version    VARCHAR(50)  NOT NULL,
    status     VARCHAR(20)  NOT NULL,
    sha256     CHAR(64)     NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (project_id, version)
);

CREATE TABLE throughline.requirement_item
(
    id               BIGSERIAL PRIMARY KEY,
    project_id       VARCHAR(100) NOT NULL,
    baseline_version VARCHAR(50)  NOT NULL,
    item_id          VARCHAR(100) NOT NULL,
    kind             VARCHAR(40)  NOT NULL,
    source           VARCHAR(40)  NOT NULL,
    statement        TEXT         NOT NULL,
    acceptance       JSONB,
    open_question    BOOLEAN      NOT NULL,
    blocks_freeze    BOOLEAN      NOT NULL,
    CONSTRAINT uq_requirement_item UNIQUE (project_id, baseline_version, item_id),
    CONSTRAINT fk_requirement_item_baseline FOREIGN KEY (project_id, baseline_version)
        REFERENCES throughline.requirement_baseline (project_id, version)
);

CREATE TABLE throughline.review_finding
(
    project_id              VARCHAR(100) NOT NULL,
    prd_version             VARCHAR(50)  NOT NULL,
    finding_id              VARCHAR(100) NOT NULL,
    type                    VARCHAR(40)  NOT NULL,
    severity                VARCHAR(20)  NOT NULL,
    status                  VARCHAR(40)  NOT NULL,
    description             TEXT         NOT NULL,
    prd_evidence            TEXT,
    suggestion              TEXT,
    related_requirement_ids JSONB        NOT NULL DEFAULT '[]'::jsonb,
    resolution              TEXT,
    created_at              TIMESTAMPTZ  NOT NULL,
    updated_at              TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (project_id, prd_version, finding_id)
);

CREATE TABLE throughline.expert_consultation
(
    project_id              VARCHAR(100) NOT NULL,
    consultation_id         VARCHAR(100) NOT NULL,
    trigger                 VARCHAR(30)  NOT NULL,
    topic                   TEXT         NOT NULL,
    question                TEXT         NOT NULL,
    advice                  TEXT         NOT NULL,
    rationale               TEXT,
    risks                   TEXT,
    related_requirement_ids JSONB        NOT NULL DEFAULT '[]'::jsonb,
    related_section_keys    JSONB        NOT NULL DEFAULT '[]'::jsonb,
    introduces_new_decision BOOLEAN      NOT NULL,
    history                 JSONB        NOT NULL,
    created_at              TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (project_id, consultation_id)
);

CREATE TABLE throughline.decision
(
    project_id              VARCHAR(100) NOT NULL,
    decision_id             VARCHAR(100) NOT NULL,
    type                    VARCHAR(40)  NOT NULL,
    summary                 TEXT         NOT NULL,
    rationale               TEXT,
    related_requirement_ids JSONB        NOT NULL DEFAULT '[]'::jsonb,
    related_consultation_id VARCHAR(100),
    status                  VARCHAR(20)  NOT NULL,
    decided_by              VARCHAR(100),
    decided_by_role         VARCHAR(40),
    created_at              TIMESTAMPTZ  NOT NULL,
    decided_at              TIMESTAMPTZ,
    PRIMARY KEY (project_id, decision_id)
);

CREATE TABLE throughline.agent_run
(
    run_id          UUID PRIMARY KEY,
    project_id      VARCHAR(100) NOT NULL,
    role            VARCHAR(40)  NOT NULL,
    idempotency_key VARCHAR(200) NOT NULL,
    input_versions  JSONB        NOT NULL DEFAULT '{}'::jsonb,
    input_summary   TEXT,
    output_summary  TEXT,
    status          VARCHAR(20)  NOT NULL,
    error_code      VARCHAR(100),
    error_message   TEXT,
    input_tokens    BIGINT       NOT NULL DEFAULT 0,
    output_tokens   BIGINT       NOT NULL DEFAULT 0,
    cost            NUMERIC(18, 6),
    created_at      TIMESTAMPTZ  NOT NULL,
    started_at      TIMESTAMPTZ,
    finished_at     TIMESTAMPTZ,
    CONSTRAINT uq_agent_run_idempotency UNIQUE (idempotency_key)
);

CREATE TABLE throughline.outbox_event
(
    event_id        UUID PRIMARY KEY,
    aggregate_type  VARCHAR(60)  NOT NULL,
    aggregate_id    VARCHAR(100) NOT NULL,
    event_type      VARCHAR(80)  NOT NULL,
    payload         JSONB        NOT NULL,
    idempotency_key VARCHAR(200) NOT NULL,
    status          VARCHAR(20)  NOT NULL,
    attempts        INT          NOT NULL DEFAULT 0,
    claimed_by      VARCHAR(100),
    claimed_at      TIMESTAMPTZ,
    processed_at    TIMESTAMPTZ,
    last_error      TEXT,
    created_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_outbox_idempotency UNIQUE (idempotency_key)
);
CREATE INDEX idx_outbox_event_claim ON throughline.outbox_event (status, created_at);