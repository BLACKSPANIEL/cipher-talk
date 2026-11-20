-- Cipher Talk: базовые расширения и служебные метаданные.
--
-- Миграции только вперёд: применённую миграцию нельзя редактировать, изменения
-- оформляются следующей.

CREATE EXTENSION IF NOT EXISTS pgcrypto;  -- gen_random_uuid(), digest()
CREATE EXTENSION IF NOT EXISTS citext;    -- email/username без учёта регистра

CREATE TABLE IF NOT EXISTS schema_meta (
    key        text PRIMARY KEY,
    value      text NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now()
);

INSERT INTO schema_meta (key, value)
VALUES ('protocol_version', '1'),
       ('schema_stage', '0')
ON CONFLICT (key) DO UPDATE
    SET value = EXCLUDED.value,
        updated_at = now();
