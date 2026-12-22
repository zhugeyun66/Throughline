-- M11：上下文保留/归档批处理索引。按并发与数据量决定是否启用时间分区（见 docs/deployment-and-operations.md）。

CREATE INDEX idx_agent_session_retention
    ON agentscope_runtime.agent_session (status, closed_at, expires_at);
CREATE INDEX idx_agent_context_entry_session_status
    ON agentscope_runtime.agent_context_entry (session_id, status);
