-- 本地开发库初始化：业务 schema。agentscope_runtime schema 在 M6 引入。
CREATE SCHEMA IF NOT EXISTS throughline;
-- M10：知识检索使用 pgvector 扩展（pgvector/pgvector:pg17 镜像自带）。
CREATE EXTENSION IF NOT EXISTS vector;
