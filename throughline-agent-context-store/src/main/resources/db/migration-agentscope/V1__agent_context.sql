-- 平台自管的 Agent 运行上下文（技术方案 §9.4）。
-- 与业务库共用实例，但使用独立 schema、独立迁移位置与独立连接池。

CREATE TABLE agentscope_runtime.agent_session
(
    session_id          VARCHAR(200) PRIMARY KEY,
    tenant_id           VARCHAR(100) NOT NULL,
    project_id          VARCHAR(100) NOT NULL,
    workflow_id         UUID         NOT NULL,
    agent_role          VARCHAR(40)  NOT NULL,
    purpose             VARCHAR(100) NOT NULL,
    role_spec_version   VARCHAR(50)  NOT NULL,
    input_versions      JSONB        NOT NULL DEFAULT '{}'::jsonb,
    status              VARCHAR(20)  NOT NULL,
    external_session_id VARCHAR(200),
    connector_type      VARCHAR(50),
    last_sequence       BIGINT       NOT NULL DEFAULT 0,
    checkpoint_sequence BIGINT       NOT NULL DEFAULT 0,
    version             BIGINT       NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ  NOT NULL,
    updated_at          TIMESTAMPTZ  NOT NULL,
    closed_at           TIMESTAMPTZ,
    expires_at          TIMESTAMPTZ
);
CREATE INDEX idx_agent_session_project ON agentscope_runtime.agent_session (project_id, workflow_id);

-- 有序上下文条目：按 session_id + sequence 追加，幂等键防止重试重复写入。
-- 载荷按原文保存为 TEXT：JSONB 会规范化空白与键序，导致内容哈希无法复核。
CREATE TABLE agentscope_runtime.agent_context_entry
(
    session_id       VARCHAR(200) NOT NULL REFERENCES agentscope_runtime.agent_session (session_id),
    sequence         BIGINT       NOT NULL,
    entry_type       VARCHAR(30)  NOT NULL,
    payload          TEXT         NOT NULL,
    content_hash     CHAR(64)     NOT NULL,
    idempotency_key  VARCHAR(200) NOT NULL,
    status           VARCHAR(20)  NOT NULL,
    artifact_version VARCHAR(50),
    created_at       TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (session_id, sequence),
    CONSTRAINT uq_agent_context_entry_idempotency UNIQUE (session_id, idempotency_key)
);

-- 检查点：最近一次完整保存、可安全恢复的位置。
CREATE TABLE agentscope_runtime.agent_checkpoint
(
    session_id          VARCHAR(200) NOT NULL REFERENCES agentscope_runtime.agent_session (session_id),
    checkpoint_sequence BIGINT       NOT NULL,
    safe_sequence       BIGINT       NOT NULL,
    summary_version     VARCHAR(50),
    artifact_versions   JSONB        NOT NULL DEFAULT '{}'::jsonb,
    idempotency_key     VARCHAR(200) NOT NULL,
    created_at          TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (session_id, checkpoint_sequence),
    CONSTRAINT uq_agent_checkpoint_idempotency UNIQUE (session_id, idempotency_key)
);
