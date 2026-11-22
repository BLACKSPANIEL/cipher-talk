# Сквозное шифрование Cipher Talk v1

Документ описывает протокол и его реализацию в `crates/cipher-core`. Он же —
источник тест-векторов в `crates/cipher-core/tests/vectors/`.

## 0. Решения и их обоснование

| Вопрос | Решение v1 | Почему | Альтернатива |
|---|---|---|---|
| Обмен ключами | **X3DH** (X25519, HKDF-SHA256, F = 0xFF × 32) | хорошо разобран, прост в реализации, совместим с libsignal-подходом | PQXDH — отложен в v1.1 |
| Постквантовая защита | зарезервировано поле `pq_bundle` в конверте, реализация в v1.1 (ML-KEM-768 + X25519, гибрид) | удваивает объём кода и векторов; сначала надо стабилизировать базу | сразу PQXDH |
| Сессия | **Double Ratchet** | forward secrecy + future secrecy, эталон | Sesame, Olm |
| AEAD | **AES-256-GCM** (ADR-0010) | аппаратный AES на ARMv8/x86, 16-байтовый тег; уникальный ключ на сообщение снимает риск повтора nonce | XChaCha20-Poly1305 |
| KDF | HKDF-SHA256, HMAC-SHA256 | стандарт, есть в обоих рантаймах | BLAKE3 |
| KEM/подпись prekeys | X25519 + **Ed25519** (отдельная пара) | нет XEdDSA: проще, стандартные крейты, меньше шансов на ошибку | XEdDSA на одном ключе |
| Группы | **sender keys** | O(n) рассылка, 1 шифротекст на сообщение, просто | MLS (RFC 9420) |
| Файлы | AES-256-GCM, ключ чанка из HKDF, ключ файла в конверте сообщения | проверяемая по чанкам расшифровка без знания размера | age/HPKE |

## 1. Примитивы

| Назначение | Алгоритм | Размеры |
|---|---|---|
| DH | X25519 (RFC 7748) | ключ 32 Б, секрет 32 Б |
| Подпись | Ed25519 (RFC 8032) | ключ 32 Б, подпись 64 Б |
| Хэш | SHA-256 / SHA-512 | 32 / 64 Б |
| KDF | HKDF-SHA256 (RFC 5869) | — |
| HMAC | HMAC-SHA256 | 32 Б |
| AEAD | AES-256-GCM (NIST SP 800-38D) | ключ 32 Б, nonce 12 Б, tag 16 Б |
| Пароль | Argon2id (m=19456 КиБ, t=2, p=1), соль 16 Б | 32 Б |
| Случайность | `OsRng` (CSPRNG ОС) | инъекция через `Rng` |

Все секреты — `Zeroize` (обнуление при `Drop`). Сравнение ключей/тегов —
constant-time (`subtle`).

## 2. Ключи устройства

Одно устройство = один участник шифрования:

```
IK_dh   : X25519 keypair   — identity для DH (X3DH DH1, DH2)
IK_sig  : Ed25519 keypair  — подпись prekeys; отпечаток для верификации
SPK     : X25519 keypair   — signed prekey, ротация раз в 7 дней
SPK_sig : Ed25519 подпись SPK_pub
OPK[i]  : X25519 keypair   — one-time prekeys, пул 100, пополнение при < 25
RK      : 32 Б             — root key сессии (для каждого пира)
```

Отпечаток устройства (safety number) считается от `IK_sig_pub` и `IK_dh_pub`:

```
FP = SHA-512("CipherTalk-fingerprint-v1" || IK_dh_pub || IK_sig_pub)
    → 30 байт → base10 (6 групп по 5 цифр) = 60 цифр
```

QR-код содержит тот же 60-значный код и `@username` (без user_id — user_id
не должен утекать через камеру в чужие руки).

**Почему две пары, а не XEdDSA.** XEdDSA позволяет подписывать тем же ключом,
что и DH, но требует нестандартной реализации преобразования ключей и битовой
совместимости — ещё один шанс на уязвимость. Две независимые пары
стандартных примитивов дешевле по риску: 32 байта в бандле и один лишний
вызов. Цена — отпечаток включает оба ключа (это даже лучше для верификации).

## 3. X3DH

### 3.1 Публикация бандла

Клиент при регистрации устройства и при ротации выкладывает:
`registration_id` (u32), `IK_dh_pub`, `IK_sig_pub`, `SPK_id`, `SPK_pub`,
`SPK_sig = Ed25519(IK_sig, SPK_pub)`, и пул `OPK_pub[i]` с `key_id`.

Сервер (`GET /v1/keys/{user_id}`) отдаёт бандл на каждое активное устройство и
помечает выданную OPK использованной (одна OPK — одному инициатору).

### 3.2 Инициатор A → получатель B

```
EK_a    = X25519 ephemeral (генерируется на сообщение)
DH1 = DH(IK_dh_a, SPK_b)
DH2 = DH(EK_a,   IK_dh_b)
DH3 = DH(EK_a,   SPK_b)
DH4 = DH(EK_a,   OPK_b)      // если OPK есть; иначе пропускается
SK  = HKDF-SHA256(
        salt = 32 × 0xFF,
        ikm  = DH1 || DH2 || DH3 || DH4,
        info = "CipherTalk-X3DH-v1",
        len  = 32)
```

`AD = IK_dh_a_pub || IK_dh_b_pub` (32+32) — привязка к обеим сторонам.

Начальное сообщение (`PreKeyMessage`) несёт: `IK_dh_a_pub`, `IK_sig_a_pub`
(для первого контакта), `EK_a_pub`, `SPK_id_b`, `OPK_id_b?`, и первый
DR-шифротекст. **Первое сообщение и есть первое сообщение Double Ratchet**
(без отдельного «пустого» пакета), как в libsignal.

Получатель выполняет обратные DH, проверяет `SPK_sig`, применяет OPK и **удаляет
её локально** (защита от повторного использования). Если OPK уже нет (гонка двух
инициаторов) — сессия всё равно устанавливается на DH1..DH3 (деградация без
one-time prekey описана в threat model).

### 3.3 Защита от повторов и переупорядочивания на этапе X3DH

- Повторная `PreKeyMessage` с той же `EK_a` не создаёт новую сессию: сообщение
  считается дублем, ответ — ранее сохранённый plaintext (если он ещё в буфере)
  или `message.ack` без побочных эффектов.
- `SPK_id` должен совпадать с активным или недавно отозванным (retention 7 дней),
  иначе сессия не устанавливается и клиент запрашивает свежий бандл.

## 4. Double Ratchet

### 4.1 Состояние

```
struct SessionState {
    root_key: [u8; 32],
    send_chain: Option<ChainState>,   // CK_s, N_s
    recv_chain: Option<ChainState>,   // CK_r, N_r
    dh_self: X25519Keypair,
    dh_remote: [u8; 32],
    pn: u32,                          // previous chain length
    skipped: BTreeMap<(u32 /*N*/, [u8;32] /*DH*/), MessageKey>, // MAX_SKIP = 1000
    version: u16,
}
```

### 4.2 KDF

```
KDF_RK(rk, dh_out) = HKDF-SHA256(salt=rk, ikm=dh_out, info="CipherTalk-RK-v1", len=64)
                     → (rk', ck)                       // 32 + 32
KDF_CK(ck)         = ( mk = HMAC-SHA256(ck, 0x01),
                       ck' = HMAC-SHA256(ck, 0x02) )
```

Ключ сообщения детерминирован из `mk`, nonce — из номера сообщения в цепочке.
Это важно для тест-векторов:

```
key   = HKDF-SHA256(salt=zeros, ikm=mk, info="CipherTalk-MSG-v1", len=32)
nonce = 8 × 0x00 || n.to_be_bytes()        // 96 бит, n из заголовка
```

Ключ уникален для каждого сообщения (KDF_CK), поэтому nonce не может
повториться под одним ключом. Повтор `(key, nonce)` дополнительно ловится
детектором повторов до расшифровки.

### 4.3 Отправка

1. Если нет `send_chain` — DH-ratchet: `dh_out = DH(dh_self, dh_remote)`,
   `(rk, ck) = KDF_RK(...)`, `dh_self = new keypair`, `dh_remote = remote_dh_from_last_recv`.
2. `(mk, ck) = KDF_CK(ck)`; `N_s += 1`.
3. `header = { dh: dh_self_pub, pn, n: N_s }` (32 + 4 + 4 Б).
4. `ct = AES-256-GCM(key, nonce, plaintext_padded, aad = header || AD)`.
5. `dh_self`, `dh_remote`, `rk`, `ck` нигде не покидают устройство.

### 4.4 Приём

1. Если `header.dh != dh_remote` — DH-ratchet получателя: пропустить сообщения
   старой цепочки (сохранить до `MAX_SKIP`), затем `KDF_RK` с
   `DH(dh_self, header.dh)`.
2. `MAX_SKIP = 1000`: если разрыв больше — ошибка `too_many_skipped`, сессия
   не продвигается (защита от DoS «прыжком» на миллион сообщений).
3. Пропущенные ключи кладутся в `skipped` с TTL 30 дней; после использования
   удаляются.
4. Расшифровка; при ошибке тега — сообщение отбрасывается, состояние не меняется
   (никаких частичных обновлений).
5. Уже использованный `(n, dh)` (есть в `skipped`, но ключ израсходован) →
   `replay_detected`.

### 4.5 Инварианты (проверяются в тестах)

- Никогда не переиспользуется `(key, nonce)`.
- После успешного DH-ratchet старые ключи удаляются (forward secrecy).
- `pn` фиксирует длину предыдущей цепочки — старые сообщения после ratchet
  расшифровываются через `skipped`.
- Все функции `cipher-core` чистые: `Rng` и `Clock` — параметры.

## 5. Группы: sender keys

### 5.1 Модель

- У каждого **отправителя** в чате своя цепочка: `SenderKeyState { chain_key, iteration, signing_seed }`.
- `SenderKeyDistributionMessage` (SKDM) доставляется **через pairwise DR-сессии**
  каждому устройству каждого участника — то есть E2E-канал доверия уже есть.
- Сообщение группы шифруется один раз: `ciphertext = AEAD(chain key)`, плюс
  `Ed25519.sign(signing_key, "CipherTalk-sk-v1" || chat_id || sender_device_id || iteration || ciphertext)`.

Подпись обязательна: цепочный ключ известен всем участникам, без подписи любой
мог бы выдавать себя за другого (`Forbidden: impersonation`).

### 5.2 Формат

```
GroupMessage {
  chat_id      : 16 Б
  sender_device: 16 Б
  iteration    : u32
  ciphertext   : AEAD(..., aad = "CipherTalk-gm-v1" || chat_id || sender_device || iteration)
  signature    : 64 Б
}
```

### 5.3 Ротация

| Событие | Действие |
|---|---|
| участник добавлен | новый участник получает SKDM; **все** остальные ротируют свои sender keys и рассылают SKDM только оставшимся (new member не получает старые ключи) |
| участник удалён/вышел | все ротируют цепочки; удалённый не получает новые SKDM |
| смена ролей, создание чата | без ротации |
| 1000 сообщений цепочки | опциональная ротация (сейчас не делается: forward secrecy даёт ротация по событиям) |

Стоимость ротации: `O(n)` DR-сообщений на изменение состава. Для 1000 участников
это 1000 шифротекстов — приемлемо для редких событий, основная причина, почему
MLS появится в v2 (см. ADR-0003).

### 5.4 Ограничения sender keys и честная формулировка

Sender keys дают: конфиденциальность от сервера, целостность через подпись,
forward secrecy при ротации. **Не дают:** посткомпрометационной безопасности
пост-фактум (компрометация устройства раскрывает будущие цепочки, пока не
случилась ротация) и защиты от «злонамеренного участника, который сдал цепочку
атакующему». В threat model это прямо написано; MLS закрывает оба пункта.

## 6. Конверт сообщения (wire format)

Единый бинарный формат для direct и group. Все числа little-endian, все
переменные поля с префиксом длины `u16`/`u32`.

```
byte 0        : version = 1
byte 1        : kind    : 1 = PreKeyMessage, 2 = WhisperMessage, 3 = SenderKeyMessage
[1]           : flags   : bit0 = есть OPK, bit1 = есть padding до 4 КиБ, остальные 0

kind=1 (PreKeyMessage):
  IK_dh_a   : 32
  IK_sig_a  : 32
  EK_a      : 32
  spk_id_b  : u32
  opk_id_b  : u32   (если flags&1)
  whisper   : WhisperMessage без префикса version/kind

kind=2 (WhisperMessage):
  dh : 32, pn : u32, n : u32
  body_len : u32, body : body_len        // AES-256-GCM ciphertext||tag

kind=3 (SenderKeyMessage):
  chat_id : 16, sender_device : 16, iteration : u32
  body_len : u32, body : body_len, sig : 64
```

Открытый текст внутри `body`:

```
plaintext := padded( msg_inner )
msg_inner :=
    msg_type : u8 (1 text, 2 file, 3 voice, 4 system, 5 call_log, 6 edit, 7 delete, 8 reaction)
    field_count : u8
    fields: [ key_len u8, key (utf8), val_len u32, val ]
```

Пример текста: `[{text: "…"}]`; файла: `[{name:"…"},{mime:"…"},{size:"…"},{key:"…"},{nonce:"…"},{attachment_id:"…"},{thumbnail_key:"…"}]`.
`attachment_id` — единственное, что сервер знает о файле; всё остальное здесь.

Паддинг: `PKCS#7`-подобный, блок 256 Б, целевой размер — до 4 КиБ для текста
(`flags&2`), до 1 % для файлов-метаданных. Паддинг скрывает длину сообщения от
сервера (частично — размер конверта всё равно виден, он округляется вверх).

## 7. Файлы

1. Клиент генерирует `file_key = 32 Б` (`OsRng`).
2. Каждый чанк открытого текста (64 КиБ) шифруется отдельным ключом:
   `chunk_key = HKDF-SHA256(salt=zeros, ikm=file_key,
   info="CipherTalk-file-chunk-v1" || counter(u32), len=32)`;
   `nonce = 8 × 0x00 || counter(u32).to_be_bytes()`;
   AAD = `"CipherTalk-file-v1" || total_chunks(u32) || counter(u32) || last_flag(u8)`.
   Порядок и количество чанков проверяются при расшифровке — перестановка/обрезка
   обнаруживается.
3. Шифротекст грузится чанками по 6 МБ (внутри чанка загрузки — целые
   64-кибибайтные блоки); сервер видит только размер и `sha256` шифротекста.
4. `file_key`, `name`, `mime`, `size`, `sha256_plaintext` —
   внутри `msg_inner` сообщения типа `file`.
5. Превью: отдельный ключ `thumb_key`, отдельный attachment, первым сообщением.

## 8. Звонки (E2E-часть)

- Медиа — DTLS-SRTP (обязательно); ключи выводятся из DTLS-хэндшейка, сервер
  их не видит.
- Верификация: SDP содержит `a=fingerprint:sha-256 ...`. Клиент сравнивает
  отпечаток DTLS-сертификата с отпечатком из подписанного SDP-блока, который
  передаётся по WS и подписывается `IK_sig` отправителя
  (`"CipherTalk-call-v1" || call_id || sdp_hash`). Несовпадение — звонок
  показывается с предупреждением, пользователь решает.
- Сигналинг сервер пересылает как непрозрачный JSON, содержимое не парсит
  (кроме `call_id` для маршрутизации).

## 9. Пароль, локальные ключи и их потеря

Ключи шифрования сообщений **не** выводятся из пароля: это нарушило бы
forward secrecy и позволило бы серверу (знающему хэш пароля) участвовать в KDF.

```
helper_key = Argon2id(password, salt = random 16 Б, m=19456, t=2, p=1)   // 32 Б
db_key     = random 32 Б                                   // ключ локальной БД
wrapped    = AES-256-GCM(helper_key, nonce, db_key, aad="CipherTalk-localdb-v1")
```

`wrapped` хранится на устройстве (файл/Keystore). Смена пароля = пересчёт
`helper_key` и переупаковка `db_key` — локальная операция, сервер не участвует.
Гость без пароля: `db_key` лежит в системном хранилище (Android Keystore,
Windows DPAPI, macOS Keychain, libsecret через Tauri).

**Последствия утери пароля — честно:** локальная история на этом устройстве
нечитаема. Восстановление через email даёт доступ к аккаунту (чаты, новые
сообщения), но не к старым сообщениям. «Восстановительной фразы» в v1 нет:
по бэкдоху она была бы эквивалентна сдаче ключей. Это решение фиксируется в
UI при регистрации (чекбокс «понимаю, что…») и на витрине.

Ключи устройств (`IK`, `SPK`, `OPK`) хранятся в том же зашифрованном хранилище.

## 10. Верификация собеседника

1. При первом чате — статус `new` (TOFU): ключ принят, но помечен.
2. `verify` (QR или 60 цифр) → `verified` (локальная метка, подписанная
   `IK_sig`, чтобы метку нельзя было подделать другим устройством).
3. Смена `IK_dh`/`IK_sig` собеседника → статус `changed`, красная плашка,
   отправка блокируется до явного подтверждения (защита от downgrade/MITM).
4. Мультиустройство: верификация — на пару устройств; «весь пользователь»
   считается верифицированным, когда верифицированы все его активные устройства.

## 11. Тест-векторы и межплатформенная совместимость

`crates/cipher-core/tests/vectors/*.json` генерируются детерминированно
(`cargo run -p xtask -- gen-vectors`), фиксируются в git и являются контрактом.

```json
{
  "case": "double_ratchet.out_of_order.3",
  "version": 1,
  "inputs": {
    "alice_ik_priv": "hex", "bob_spk_priv": "hex",
    "messages": ["hex", "hex", "hex"]
  },
  "expect": {
    "plaintexts": ["hex", "hex", "hex"],
    "alice_state_after": "sha256(serialized state)",
    "errors": []
  },
  "negative": { "replay_after_decode": "replay_detected" }
}
```

Покрытие векторов: X3DH (с OPK и без), первый DR-обмен, 100 сообщений подряд,
пропуск/переупорядочивание, `MAX_SKIP` fail, повтор (replay), sender key
шифрование/подпись/ротация, паддинг, файловые чанки (3 чанка, обрезка, перестановка),
HKDF/HMAC/KDF_RK/KDF_CK на фиксированных ключах.

Как обеспечивается совместимость Android:

| Вариант | Плюсы | Минусы | Решение |
|---|---|---|---|
| **UniFFI** (Rust `cdylib` + сгенерированные Kotlin-биндинги) | одна реализация крипто → байтовая совместимость гарантирована; тест-векторы прогоняются на той же библиотеке через JNI | нужен NDK, 4 ABI (~2 МБ на ABI), отладка JNI | **выбран** |
| Порт на Kotlin с общими векторами | нет NDK, «чистый» Kotlin | две реализации Double Ratchet → гарантированный дрейф и две поверхности атак | отклонён |

CI: `cargo test -p cipher-core` (Rust) + Gradle-тест `CryptoInteropTest`, который
читает те же JSON через UniFFI-биндинги и сверяет результаты. Расхождение — красный CI.

## 12. Структура и API `cipher-core`

```
cipher-core/src/
├── lib.rs          // публичный API, реэкспорт
├── keys.rs         // IdentityKey, SignedPrekey, OneTimePrekey, отпечатки
├── x3dh.rs         // establish_initiator / establish_responder + PreKeyBundle
├── ratchet.rs      // SessionState, encrypt/decrypt, skipped keys
├── session.rs      // SessionManager: одна сессия на (chat, peer_device)
├── senderkey.rs    // SenderKeyState, SKDM, group encrypt/decrypt
├── envelope.rs     // бинарный формат, версия, паддинг
├── filecrypto.rs   // AES-256-GCM по чанкам: encrypt_chunk / decrypt_chunk
├── localcrypto.rs  // Argon2id обёртка db_key, keystore trait
├── verify.rs       // safety number, QR-payload, статусы
└── testvec.rs      // сериализация состояния для сверки (только feature = "testvec")
```

Публичный API (Rust, используется сервером для тестов и десктопом):

```rust
pub struct CipherCore { /* Rng + Clock */ }

impl CipherCore {
    pub fn identity_keys(&self) -> IdentityKeyPair;
    pub fn prekey_bundle(&self, identity: &IdentityKeyPair, spk: &SignedPrekey,
                         opks: &[OneTimePrekey]) -> PreKeyBundle;

    pub fn establish_initiator(&self, bundle: &PeerBundle) -> Result<(SessionState, PreKeyMessage)>;
    pub fn establish_responder(&self, identity: &IdentityKeyPair,
                               local_spk: &SignedPrekey, local_opks: &mut OneTimePrekeyStore,
                               msg: &PreKeyMessage) -> Result<(SessionState, Vec<u8>)>;

    pub fn encrypt(&self, session: &mut SessionState, plaintext: &[u8]) -> Result<WhisperMessage>;
    pub fn decrypt(&self, session: &mut SessionState, msg: &WhisperMessage) -> Result<Vec<u8>>;
}
```

Ошибки — единый `enum CryptoError { InvalidSignature, UnknownPrekey, TooManySkipped,
ReplayDetected, BadPadding, DecryptFailed, UnsupportedVersion }`, маппится в
`cipher-proto::ErrorCode` для клиентов. `cipher-core` не логирует секреты и не
делает сетевых вызовов.

## 13. Что остаётся вне v1 (и как это учтено)

| Отложено | Почему | Учёт в архитектуре |
|---|---|---|
| PQXDH (ML-KEM) | объём и векторы | поле `pq_bundle` в конверте, версия протокола |
| MLS для групп | сложность, зрелость | `cipher_type` = 4 зарезервирован; sender keys в отдельном модуле |
| Синхронизация истории между устройствами | нужен отдельный протокол передачи ключей + доверие устройств | устройства уже отдельные участники |
| Seal sender (скрытие отправителя) | сервер маршрутизирует по отправителю | отдельный `sealed_sender` envelope в v2 |
| Post-compromise security для групп | следствие sender keys | ротация по событиям + план MLS |
