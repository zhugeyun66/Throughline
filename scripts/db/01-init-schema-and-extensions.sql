-- 01-init-schema-and-extensions.sql
-- 用途：连接目标数据库后，创建业务/上下文 schema 与 pgvector 扩展（可重复执行）。
-- 运行身份：目标数据库 owner（推荐，例如 throughline 或 ytk）。
-- 用法：
--   psql -h <db-host> -p 5432 -U <app-user> -d throughline \
--     -v ON_ERROR_STOP=1 -f scripts/db/01-init-schema-and-extensions.sql
--
-- 说明：
-- - 表结构与版本记录由应用启动时 Flyway 自动初始化（见 V1–V6 / agentscope_runtime V1–V2），
--   本脚本只负责 schema 与扩展；不手工建业务表。
-- - CREATE EXTENSION vector 需要 pgvector 已安装且当前账号具备相应权限（通常需要管理员/超级用户）。
--   若当前账号无权限，请让 DBA 以管理员执行 `CREATE EXTENSION IF NOT EXISTS vector;`；
--   核心流程不依赖 vector，仅当启用 Spring AI 且 vector-store=pgvector 时需要。

CREATE SCHEMA IF NOT EXISTS throughline;
CREATE SCHEMA IF NOT EXISTS agentscope_runtime;

-- pgvector 扩展（部署在 public，保证通过标准 search_path 可解析 vector 类型）
CREATE EXTENSION IF NOT EXISTS vector SCHEMA public;

\echo 'schemas and vector extension ready'
