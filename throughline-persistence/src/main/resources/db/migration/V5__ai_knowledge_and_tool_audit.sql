-- M10 Spring AI 可选增强：知识文档/切片元数据与只读工具调用审计（技术方案 §10.2、§10.3）。

CREATE TABLE throughline.knowledge_document
(
    id              VARCHAR(120) PRIMARY KEY,
    project_scope   VARCHAR(100) NOT NULL,
    title           TEXT         NOT NULL,
    source          TEXT         NOT NULL,
    version         VARCHAR(80)  NOT NULL,
    doc_type        VARCHAR(60)  NOT NULL,
    classification  VARCHAR(40)  NOT NULL,
    approval_status VARCHAR(30)  NOT NULL,
    effective_from  TIMESTAMPTZ,
    effective_to    TIMESTAMPTZ,
    content_sha256  CHAR(64)     NOT NULL,
    index_version   INT          NOT NULL DEFAULT 0,
    content         TEXT         NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_knowledge_document_scope ON throughline.knowledge_document (project_scope, approval_status);

CREATE TABLE throughline.knowledge_chunk
(
    document_id        VARCHAR(120) NOT NULL REFERENCES throughline.knowledge_document (id) ON DELETE CASCADE,
    index_version      INT          NOT NULL,
    chunk_index        INT          NOT NULL,
    vector_document_id VARCHAR(220) NOT NULL,
    citation_id        VARCHAR(260) NOT NULL,
    char_start         INT          NOT NULL,
    char_end           INT          NOT NULL,
    content            TEXT         NOT NULL,
    content_sha256     CHAR(64)     NOT NULL,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (document_id, index_version, chunk_index)
);

CREATE TABLE throughline.tool_call_audit
(
    id               BIGSERIAL PRIMARY KEY,
    actor_id         VARCHAR(100) NOT NULL,
    actor_role       VARCHAR(40)  NOT NULL,
    project_id       VARCHAR(100) NOT NULL,
    tool_name        VARCHAR(100) NOT NULL,
    arguments_digest CHAR(64)     NOT NULL,
    outcome          VARCHAR(40)  NOT NULL,
    error_code       VARCHAR(80),
    latency_ms       BIGINT       NOT NULL,
    called_at        TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_tool_call_audit_project ON throughline.tool_call_audit (project_id, called_at);
