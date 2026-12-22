-- M11 生产化：高频运维/查询路径索引（不改表结构；上下文表索引见 agentscope_runtime V2）。

CREATE INDEX idx_workflow_instance_state ON throughline.workflow_instance (state);
CREATE INDEX idx_workflow_event_occurred ON throughline.workflow_event (occurred_at);
CREATE INDEX idx_agent_run_status_created ON throughline.agent_run (status, created_at);
CREATE INDEX idx_outbox_claimed ON throughline.outbox_event (status, claimed_at);
CREATE INDEX idx_review_finding_project_status ON throughline.review_finding (project_id, status, severity);
