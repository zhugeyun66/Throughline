-- M7 高权限动作审计（技术方案 §15）：记录谁在何时基于哪个版本做出了什么决定，不保存完整业务正文。

CREATE TABLE throughline.audit_log
(
    id               BIGSERIAL PRIMARY KEY,
    project_id       VARCHAR(100) NOT NULL,
    workflow_id      UUID         NOT NULL,
    action           VARCHAR(60)  NOT NULL,
    actor_id         VARCHAR(100) NOT NULL,
    actor_role       VARCHAR(40)  NOT NULL,
    resource_version VARCHAR(100),
    idempotency_key  VARCHAR(200) NOT NULL,
    occurred_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_audit_log_action UNIQUE (workflow_id, action, idempotency_key)
);
CREATE INDEX idx_audit_log_project ON throughline.audit_log (project_id, occurred_at);
