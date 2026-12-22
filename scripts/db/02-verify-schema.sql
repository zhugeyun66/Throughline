-- 02-verify-schema.sql
-- 用途：应用首次启动（Flyway 自动建表）后核对迁移记录与表清单。
-- 用法：psql -h <db-host> -p 5432 -U <app-user> -d throughline -f scripts/db/02-verify-schema.sql

\echo '== throughline Flyway history (expect V1..V6, all success = t) =='
SELECT installed_rank, version, description, success
FROM throughline.flyway_schema_history
ORDER BY installed_rank;

\echo '== agentscope_runtime Flyway history (expect V1..V2, all success = t) =='
SELECT installed_rank, version, description, success
FROM agentscope_runtime.flyway_schema_history
ORDER BY installed_rank;

\echo '== Tables in throughline (expect 19 tables + flyway_schema_history) =='
SELECT table_name
FROM information_schema.tables
WHERE table_schema = 'throughline'
ORDER BY table_name;

\echo '== Tables in agentscope_runtime (expect agent_session / agent_context_entry / agent_checkpoint) =='
SELECT table_name
FROM information_schema.tables
WHERE table_schema = 'agentscope_runtime'
ORDER BY table_name;

\echo '== Bootstrap marker =='
SELECT bootstrap_key, bootstrap_val
FROM throughline.platform_bootstrap
ORDER BY bootstrap_key;

\echo '== pgvector extension (empty means AI RAG off or extension not installed) =='
SELECT extname, extversion
FROM pg_extension
WHERE extname = 'vector';
