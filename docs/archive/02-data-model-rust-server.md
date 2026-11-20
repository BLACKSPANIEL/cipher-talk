# Модель данных (PostgreSQL 17)

Полная целевая схема. Миграции применяются через `sqlx migrate` и раскладываются
по этапам:

| Миграция | Этап | Содержимое |
|---|---|---|
| `0001_extensions.sql` | 0 | расширения `pgcrypto`/`citext`, `schema_meta` |
| `0002_auth.sql` | 1 | `users`, `email_verifications`, `password_resets`, `sessions`, `devices`, prekeys |
| `0003_chats.sql` | 2 | `chats`, `chat_members`, `chat_invites` |
| `0004_messages.sql` | 2 | `messages`, `message_envelopes`, `message_receipts`, `message_nonces`, `reactions`, функция `ensure_message_partition()` |
| `0005_uploads.sql` | 4 | `upload_sessions`, `attachments` |
| `0006_calls.sql` | 5 | `call_sessions` |
| `0007_audit.sql` | 1 | `audit_log` |

Соглашения: `uuid` — первичные ключи (`gen_random_uuid()`); все временные метки —
`timestamptz` в UTC; `citext` — email/username; мягкое удаление — `deleted_at`
(кроме `messages`, где содержимое обнуляется, см. ниже).

---

## 1. Расширения и служебное

```sql
CREATE EXTENSION IF NOT EXISTS pgcrypto;   -- gen_random_uuid, digest
CREATE EXTENSION IF NOT EXISTS citext;     -- email/username без учёта регистра

CREATE TABLE schema_meta (
    key   text PRIMARY KEY,
    value text NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now()
);
INSERT INTO schema_meta (key, value) VALUES ('protocol_version', '1');
```

## 2. Пользователи и аутентификация

```sql
CREATE TABLE users (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    kind              text NOT NULL DEFAULT 'user'
                      CHECK (kind IN ('user', 'guest')),
    email             citext,
    email_verified_at timestamptz,
    password_hash     text,
    display_name      text NOT NULL CHECK (char_length(display_name) BETWEEN 1 AND 64),
    username          citext CHECK (username ~ '^[a-z0-9_]{3,32}$'),
    avatar_key        text,
    status            text NOT NULL DEFAULT 'active'
                      CHECK (status IN ('active', 'suspended', 'deleted')),
    guest_expires_at  timestamptz,
    last_seen_at      timestamptz,
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT users_kind_shape CHECK (
        (kind = 'guest' AND email IS NULL AND password_hash IS NULL)
     OR (kind = 'user'  AND email IS NOT NULL AND password_hash IS NOT NULL)
    ),
    CONSTRAINT users_guest_expiry CHECK (
        (kind = 'guest' AND guest_expires_at IS NOT NULL)
     OR (kind = 'user'  AND guest_expires_at IS NULL)
    )
);

CREATE UNIQUE INDEX users_email_key    ON users (email)    WHERE email IS NOT NULL;
CREATE UNIQUE INDEX users_username_key ON users (username) WHERE username IS NOT NULL;
CREATE INDEX users_guest_expiry_idx ON users (guest_expires_at) WHERE kind = 'guest';

CREATE TABLE email_verifications (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    email      citext NOT NULL,
    code_hash  bytea NOT NULL,          -- sha256(код), сам код не хранится
    token_hash bytea NOT NULL UNIQUE,   -- sha256(токен из ссылки)
    attempts   smallint NOT NULL DEFAULT 0,
    expires_at timestamptz NOT NULL,
    consumed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX email_verifications_user_idx ON email_verifications (user_id);

CREATE TABLE password_resets (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash  bytea NOT NULL UNIQUE,
    expires_at  timestamptz NOT NULL,
    consumed_at timestamptz,
    requested_ip inet,
    created_at  timestamptz NOT NULL DEFAULT now()
);

-- Refresh-токены: в БД только sha256, сам токен у клиента.
CREATE TABLE sessions (
    id                 uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id            uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    device_id          uuid NOT NULL,              -- FK добавляется в 0002 (devices ниже)
    family_id          uuid NOT NULL,              -- цепочка ротаций, отзыв всей семьи
    refresh_token_hash bytea NOT NULL UNIQUE,
    user_agent         text,
    ip                 inet,
    issued_at          timestamptz NOT NULL DEFAULT now(),
    expires_at         timestamptz NOT NULL,
    rotated_from       uuid REFERENCES sessions(id),
    revoked_at         timestamptz,
    revoke_reason      text
);
CREATE INDEX sessions_user_idx   ON sessions (user_id) WHERE revoked_at IS NULL;
CREATE INDEX sessions_family_idx ON sessions (family_id);

-- Устройства: отдельный участник шифрования, отдельные prekeys.
CREATE TABLE devices (
    id                      uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id                 uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name                    text NOT NULL CHECK (char_length(name) BETWEEN 1 AND 64),
    platform                text NOT NULL
                            CHECK (platform IN ('android', 'ios', 'windows', 'macos', 'linux', 'web')),
    registration_id         integer NOT NULL,
    identity_key_public     bytea NOT NULL CHECK (octet_length(identity_key_public) = 32),  -- X25519
    signing_key_public      bytea NOT NULL CHECK (octet_length(signing_key_public) = 32),   -- Ed25519
    signed_prekey_id        integer NOT NULL,
    signed_prekey_public    bytea NOT NULL CHECK (octet_length(signed_prekey_public) = 32),
    signed_prekey_signature bytea NOT NULL CHECK (octet_length(signed_prekey_signature) = 64),
    signed_prekey_created_at timestamptz NOT NULL DEFAULT now(),
    push_token              text,
    push_enabled            boolean NOT NULL DEFAULT true,
    last_seen_at            timestamptz,
    created_at              timestamptz NOT NULL DEFAULT now(),
    revoked_at              timestamptz
);
CREATE INDEX devices_user_idx ON devices (user_id) WHERE revoked_at IS NULL;
ALTER TABLE sessions
    ADD CONSTRAINT sessions_device_fk
    FOREIGN KEY (device_id) REFERENCES devices(id) ON DELETE CASCADE;

-- Пул one-time prekeys: сервер выдаёт по одному и удаляет.
CREATE TABLE one_time_prekeys (
    device_id  uuid NOT NULL REFERENCES devices(id) ON DELETE CASCADE,
    key_id     integer NOT NULL,
    public_key bytea NOT NULL CHECK (octet_length(public_key) = 32),
    created_at timestamptz NOT NULL DEFAULT now(),
    used_at    timestamptz,
    PRIMARY KEY (device_id, key_id)
);
CREATE INDEX otpk_available_idx ON one_time_prekeys (device_id) WHERE used_at IS NULL;

-- История signed prekeys (для повторной выдачи бандла, если клиент ещё не обновил).
CREATE TABLE signed_prekeys (
    device_id  uuid NOT NULL REFERENCES devices(id) ON DELETE CASCADE,
    key_id     integer NOT NULL,
    public_key bytea NOT NULL CHECK (octet_length(public_key) = 32),
    signature  bytea NOT NULL CHECK (octet_length(signature) = 64),
    created_at timestamptz NOT NULL DEFAULT now(),
    retired_at timestamptz,
    PRIMARY KEY (device_id, key_id)
);
```

## 3. Чаты

```sql
CREATE TABLE chats (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    type       text NOT NULL CHECK (type IN ('direct', 'group')),
    title      text CHECK (char_length(title) BETWEEN 1 AND 64),
    avatar_key text,
    creator_id uuid NOT NULL REFERENCES users(id),
    direct_key text,                       -- 'least:greatest' для direct, NULL для group
    next_seq   bigint NOT NULL DEFAULT 1,  -- атомарный счётчик порядка
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    deleted_at timestamptz,

    CONSTRAINT chats_shape CHECK (
        (type = 'direct' AND direct_key IS NOT NULL AND title IS NULL)
     OR (type = 'group'  AND direct_key IS NULL     AND title IS NOT NULL)
    )
);
CREATE UNIQUE INDEX chats_direct_key ON chats (direct_key) WHERE direct_key IS NOT NULL;

CREATE TABLE chat_members (
    chat_id      uuid NOT NULL REFERENCES chats(id) ON DELETE CASCADE,
    user_id      uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role         text NOT NULL DEFAULT 'member' CHECK (role IN ('owner', 'admin', 'member')),
    joined_at    timestamptz NOT NULL DEFAULT now(),
    invited_by   uuid REFERENCES users(id),
    muted_until  timestamptz,
    notifications text NOT NULL DEFAULT 'all' CHECK (notifications IN ('all', 'mentions', 'none')),
    last_read_seq bigint NOT NULL DEFAULT 0,
    PRIMARY KEY (chat_id, user_id)
);
CREATE INDEX chat_members_user_idx ON chat_members (user_id);
-- в группе может быть только один owner
CREATE UNIQUE INDEX chat_members_one_owner ON chat_members (chat_id) WHERE role = 'owner';

CREATE TABLE chat_invites (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    chat_id     uuid NOT NULL REFERENCES chats(id) ON DELETE CASCADE,
    token_hash  bytea NOT NULL UNIQUE,
    role        text NOT NULL DEFAULT 'member' CHECK (role IN ('admin', 'member')),
    created_by  uuid NOT NULL REFERENCES users(id),
    max_uses    integer,                 -- NULL = без ограничения
    uses        integer NOT NULL DEFAULT 0,
    expires_at  timestamptz,
    revoked_at  timestamptz,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX chat_invites_chat_idx ON chat_invites (chat_id) WHERE revoked_at IS NULL;
```

## 4. Сообщения (партиционирование по времени)

`messages` партиционируется по `created_at` помесячно. Особенность: уникальность
`(chat_id, seq)` на партиционированной таблице объявить нельзя (уникальный индекс
должен включать ключ партиционирования), поэтому:

- глобальная уникальность `seq` гарантируется атомарным `UPDATE chats SET next_seq = next_seq + 1 RETURNING next_seq`;
- уникальный индекс `(chat_id, seq)` создаётся **на каждой партиции** функцией
  `ensure_message_partition()` — вставка идёт через родителя, индекс ребёнка
  проверяется и защищает от дублей;
- идемпотентность повторной отправки — `(chat_id, sender_device_id, client_nonce)`.

```sql
CREATE TABLE messages (
    id               uuid NOT NULL DEFAULT gen_random_uuid(),
    created_at       timestamptz NOT NULL DEFAULT now(),
    chat_id          uuid NOT NULL,
    seq              bigint NOT NULL,
    sender_id        uuid NOT NULL,
    sender_device_id uuid NOT NULL,
    client_nonce     uuid,
    msg_type         text NOT NULL CHECK (msg_type IN ('text', 'file', 'voice', 'system', 'call_log')),
    cipher_type      smallint NOT NULL CHECK (cipher_type IN (1, 2, 3)),
        -- 1 = direct, Double Ratchet на устройство-получатель (шифротекст в message_envelopes)
        -- 2 = group sender key (общий шифротекст здесь)
        -- 3 = системное событие (добавлен участник и т.п., шифруется sender key)
    ciphertext       bytea,            -- для cipher_type = 2/3
    envelope_count   smallint NOT NULL DEFAULT 0,
    attachment_id    uuid,             -- FK в этапе 4 (0005_uploads.sql)
    reply_to_id      uuid,
    reply_to_seq     bigint,
    edited_at        timestamptz,
    deleted_at       timestamptz,
    deleted_by       uuid,

    PRIMARY KEY (id, created_at),
    CONSTRAINT messages_cipher_shape CHECK (
        (cipher_type IN (2, 3) AND ciphertext IS NOT NULL AND envelope_count = 0)
     OR (cipher_type = 1      AND ciphertext IS NULL     AND envelope_count > 0)
    )
) PARTITION BY RANGE (created_at);

-- Партиции + индексы создаются функцией (см. ниже), пример:
--   messages_2026_11, messages_2026_12, ...
```

```sql
-- Конверт: свой шифротекст на каждое устройство-получатель (direct).
CREATE TABLE message_envelopes (
    message_id         uuid NOT NULL,
    message_created_at timestamptz NOT NULL,
    recipient_device_id uuid NOT NULL,
    ciphertext         bytea NOT NULL,
    header             bytea NOT NULL,   -- заголовок DR: dh_pub, pn, n
    created_at         timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (message_id, message_created_at, recipient_device_id),
    FOREIGN KEY (message_id, message_created_at)
        REFERENCES messages (id, created_at) ON DELETE CASCADE
) PARTITION BY RANGE (created_at);

-- Состояние доставки/прочтения по устройствам.
CREATE TABLE message_receipts (
    message_id         uuid NOT NULL,
    message_created_at timestamptz NOT NULL,
    device_id          uuid NOT NULL,
    delivered_at       timestamptz,
    read_at            timestamptz,
    PRIMARY KEY (message_id, message_created_at, device_id),
    FOREIGN KEY (message_id, message_created_at)
        REFERENCES messages (id, created_at) ON DELETE CASCADE
) PARTITION BY RANGE (created_at);

-- Идемпотентность отправки. Отдельная непартиционированная таблица, потому что
-- UNIQUE-индекс на партиционированной таблице обязан включать created_at, а
-- ON CONFLICT работает только с полноценным уникальным индексом родителя.
CREATE TABLE message_nonces (
    chat_id          uuid NOT NULL,
    sender_device_id uuid NOT NULL,
    client_nonce     uuid NOT NULL,
    message_id       uuid,
    message_created_at timestamptz,
    created_at       timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (chat_id, sender_device_id, client_nonce)
);
CREATE INDEX message_nonces_message_idx ON message_nonces (message_id);
-- записи старше 7 дней удаляются фоновой задачей

CREATE TABLE reactions (
    message_id         uuid NOT NULL,
    message_created_at timestamptz NOT NULL,
    user_id            uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    emoji              text NOT NULL CHECK (char_length(emoji) BETWEEN 1 AND 16),
    created_at         timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (message_id, message_created_at, user_id),
    FOREIGN KEY (message_id, message_created_at)
        REFERENCES messages (id, created_at) ON DELETE CASCADE
);
```

### Функция создания партиций

```sql
CREATE OR REPLACE FUNCTION ensure_message_partition(month_start date)
RETURNS void LANGUAGE plpgsql AS $$
DECLARE
    parent      text;
    suffix      text := to_char(month_start, 'YYYY_MM');
    next_month  date := (month_start + interval '1 month')::date;
    stmt        text;
BEGIN
    FOREACH parent IN ARRAY ARRAY['messages', 'message_envelopes', 'message_receipts'] LOOP
        EXECUTE format(
            'CREATE TABLE IF NOT EXISTS %I PARTITION OF %I FOR VALUES FROM (%L) TO (%L)',
            parent || '_' || suffix, parent, month_start, next_month
        );
        IF parent = 'messages' THEN
            EXECUTE format(
                'CREATE UNIQUE INDEX IF NOT EXISTS %I ON %I (chat_id, seq)',
                parent || '_' || suffix || '_chat_seq_uidx', parent || '_' || suffix
            );
        END IF;
    END LOOP;

    -- индексы чтения (создаются на родителе один раз, наследуются новыми партициями)
    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE indexname = 'messages_chat_seq_idx') THEN
        CREATE INDEX messages_chat_seq_idx ON messages (chat_id, seq DESC);
        CREATE INDEX messages_sender_idx   ON messages (sender_id, created_at DESC);
        CREATE INDEX messages_created_idx  ON messages (created_at);
        CREATE INDEX messages_attachment_idx ON messages (attachment_id) WHERE attachment_id IS NOT NULL;
        CREATE INDEX msg_env_device_idx    ON message_envelopes (recipient_device_id, created_at);
        CREATE INDEX msg_rcpt_device_idx   ON message_receipts (device_id, created_at)
            WHERE delivered_at IS NOT NULL AND read_at IS NULL;
    END IF;
END $$;
```

При старте сервер и ежедневный таймер вызывают `ensure_message_partition` на
текущий и следующие 3 месяца. Партиции старше срока хранения отвязываются
(`DETACH PARTITION`) и удаляются фоновой задачей.

### Удаление «для всех»

Сервер обнуляет содержимое, сохраняя строку для порядка и счётчиков:

```sql
UPDATE messages
   SET deleted_at = now(), deleted_by = $2,
       ciphertext = NULL, envelope_count = 0, edited_at = NULL
 WHERE id = $1 AND deleted_at IS NULL;
DELETE FROM message_envelopes WHERE message_id = $1;
```

`messages_cipher_shape` при этом не нарушается: у удалённого сообщения
`ciphertext IS NULL AND envelope_count = 0`, поэтому CHECK ослабляется условием
`deleted_at IS NOT NULL`:

```sql
ALTER TABLE messages DROP CONSTRAINT messages_cipher_shape;
ALTER TABLE messages ADD CONSTRAINT messages_cipher_shape CHECK (
    deleted_at IS NOT NULL
 OR (cipher_type IN (2, 3) AND ciphertext IS NOT NULL AND envelope_count = 0)
 OR (cipher_type = 1      AND ciphertext IS NULL     AND envelope_count > 0)
);
```

## 5. Вложения (этап 4)

**Отклонение от наброска в задании, осознанное:** в `attachments` нет
`encrypted_key`/`nonce`. Ключ файла передаётся только внутри зашифрованного
сообщения. Если бы ключ лежал в БД в открытом виде или в виде, который сервер
может расшифровать, E2E для файлов переставал бы существовать. Сервер видит
только размер и хэш шифротекста.

```sql
CREATE TABLE upload_sessions (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id         uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    chat_id          uuid REFERENCES chats(id) ON DELETE CASCADE,
    total_size       bigint NOT NULL CHECK (total_size BETWEEN 1 AND 2147483648),
    chunk_size       integer NOT NULL DEFAULT 4194304,
    chunk_count      integer NOT NULL,
    received_chunks  bytea NOT NULL,           -- битовая карта
    storage_key      text NOT NULL,
    created_at       timestamptz NOT NULL DEFAULT now(),
    expires_at       timestamptz NOT NULL DEFAULT now() + interval '24 hours',
    completed_at     timestamptz,
    aborted_at       timestamptz
);
CREATE INDEX upload_sessions_owner_idx ON upload_sessions (owner_id) WHERE completed_at IS NULL;

CREATE TABLE attachments (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id      uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    chat_id       uuid REFERENCES chats(id) ON DELETE SET NULL,
    upload_id     uuid REFERENCES upload_sessions(id),
    storage_key   text NOT NULL UNIQUE,
    size_encrypted bigint NOT NULL CHECK (size_encrypted > 0),
    sha256_encrypted bytea NOT NULL CHECK (octet_length(sha256_encrypted) = 32),
    created_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    expires_at    timestamptz              -- для гостей и «битых» загрузок
);
CREATE INDEX attachments_owner_idx ON attachments (owner_id) WHERE deleted_at IS NULL;
CREATE INDEX attachments_chat_idx  ON attachments (chat_id)  WHERE deleted_at IS NULL;
CREATE INDEX attachments_expiry_idx ON attachments (expires_at) WHERE expires_at IS NOT NULL;
```

Квота считается агрегатом `SUM(size_encrypted)` по `attachments` владельца.

## 6. Звонки (этап 5)

```sql
CREATE TABLE call_sessions (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    chat_id      uuid NOT NULL REFERENCES chats(id) ON DELETE CASCADE,
    scope        text NOT NULL DEFAULT 'direct' CHECK (scope IN ('direct', 'group')),
    media        text NOT NULL DEFAULT 'audio' CHECK (media IN ('audio', 'video')),
    initiator_id uuid NOT NULL REFERENCES users(id),
    callee_id    uuid REFERENCES users(id),            -- NULL для group
    state        text NOT NULL DEFAULT 'ringing'
                 CHECK (state IN ('ringing', 'active', 'ended', 'declined', 'missed', 'failed')),
    started_at   timestamptz NOT NULL DEFAULT now(),
    answered_at  timestamptz,
    ended_at     timestamptz,
    end_reason   text
);
CREATE INDEX call_sessions_chat_idx ON call_sessions (chat_id, started_at DESC);
```

Сигналинг (SDP/ICE) не хранится: только пересылается через WS. В БД — метаданные
для истории и счётчиков.

## 7. Аудит

```sql
CREATE TABLE audit_log (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id   uuid,
    action     text NOT NULL,          -- 'auth.login', 'device.revoked', 'message.delete_all', ...
    target_type text,
    target_id  text,
    ip         inet,
    user_agent text,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX audit_log_actor_idx ON audit_log (actor_id, created_at DESC);
CREATE INDEX audit_log_created_idx ON audit_log (created_at);
```

## 8. Правила и инварианты

1. Сервер не хранит открытый текст: `messages.ciphertext`/`message_envelopes.ciphertext`
   — только шифротекст.
2. Порядок: `messages.seq` уникален в пределах чата, выдаётся атомарно, никогда
   не переиспользуется.
3. Идемпотентность — через `message_nonces`, а не `ON CONFLICT` на `messages`
   (см. комментарий к таблице):
   ```sql
   INSERT INTO message_nonces (chat_id, sender_device_id, client_nonce)
   VALUES ($1, $2, $3)
   ON CONFLICT (chat_id, sender_device_id, client_nonce) DO NOTHING
   RETURNING 1;                    -- пусто → это повтор
   ```
   Повтор: читаем `message_nonces.message_id` (если он ещё NULL — запрос в полёте,
   отвечаем `409 in_flight`), возвращаем `{id, seq}` существующего сообщения.
   Обе операции — в одной транзакции с выдачей `seq` и вставкой сообщения.
4. Мягкое удаление пользователя (`status='deleted'`) сохраняет `user_id` в чатах и
   сообщениях, но `display_name` заменяется на «Удалённый пользователь», email
   обнуляется.
5. Гость: `guest_expires_at`; фоновая задача удаляет просроченных гостей и их
   `messages`/`attachments` (каскадом через чаты, где он единственный участник).
6. Членство проверяется на каждом запросе к чату: `chat_members` (индекс PK).
7. Ретеншн: сообщения и вложения старше 365 дней (для аккаунтов) удаляются
   задачей; клиент хранит историю локально и не теряет её.
