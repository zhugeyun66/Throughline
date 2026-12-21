-- M0 基线：只建立启动标记表，业务表在 M4 引入。
-- schema throughline 由 Flyway（spring.flyway.create-schemas）创建，本地开发库由 docker/postgres/init 初始化脚本创建。
CREATE TABLE IF NOT EXISTS throughline.platform_bootstrap
(
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    bootstrap_key VARCHAR(100) NOT NULL UNIQUE,
    bootstrap_val TEXT         NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

INSERT INTO throughline.platform_bootstrap (bootstrap_key, bootstrap_val)
VALUES ('milestone', 'M0')
ON CONFLICT (bootstrap_key) DO NOTHING;