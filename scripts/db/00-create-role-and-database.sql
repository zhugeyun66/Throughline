-- 00-create-role-and-database.sql
-- 用途：在已有 PostgreSQL 服务器上创建应用账号与业务数据库（只需执行一次）。
-- 运行身份：具有 CREATEROLE / CREATEDB 权限的管理员账号（如 postgres、ytk 等）。
-- 用法（密码请用强密码替换，不要把真实密码写进仓库）：
--   psql -h <db-host> -p 5432 -U <admin-user> -d postgres \
--     -v ON_ERROR_STOP=1 \
--     -v app_user=throughline \
--     -v app_password='<强密码>' \
--     -v db_name=throughline \
--     -f scripts/db/00-create-role-and-database.sql
--
-- 如果服务器已有可用账号（例如 ytk），可跳过本文件，直接：
--   CREATE DATABASE throughline OWNER ytk ENCODING 'UTF8';
-- 应用则使用 THROUGHLINE_DB_USER=ytk / THROUGHLINE_DB_PASSWORD=... 连接。

-- 1) 创建或更新应用账号（已存在则同步密码，不改动其他属性）
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'app_user', :'app_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'app_user') \gexec

SELECT format('ALTER ROLE %I LOGIN PASSWORD %L', :'app_user', :'app_password')
WHERE EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'app_user') \gexec

-- 2) 创建业务数据库（已存在则不重复创建）
SELECT format('CREATE DATABASE %I OWNER %I ENCODING ''UTF8''', :'db_name', :'app_user')
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = :'db_name') \gexec

\echo 'role/database ready (existing objects were left untouched)'
