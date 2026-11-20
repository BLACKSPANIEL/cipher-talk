# Как запустить и проверить

## 1. Локальное окружение (Windows, без Docker)

В этой рабочей машине тулчейн установлен портативно:

```powershell
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass -Force   # если политика запрещает скрипты
. E:\toolchains\env.ps1     # PATH: rust/mingw/postgres, DATABASE_URL
```

Что внутри `env.ps1`:

| Переменная | Значение |
|---|---|
| `CARGO_HOME` / `RUSTUP_HOME` | `%USERPROFILE%\.cargo`, `%USERPROFILE%\.rustup` |
| `PATH` | `E:\toolchains\mingw64\bin`, `%USERPROFILE%\.cargo\bin`, `E:\toolchains\pgsql\bin` |
| `DATABASE_URL` | `postgres://postgres@127.0.0.1:55432/cipher_talk` |

PostgreSQL 17.6 — портативная сборка в `E:\toolchains\pgsql`, данные в
`E:\toolchains\pgdata`, порт `55432`, авторизация `trust` (только localhost).
Запуск: `E:\toolchains\start-postgres.ps1` (создаёт кластер и БД при первом запуске).

## 2. Сборка и тесты

```powershell
cargo build --workspace
cargo test --workspace          # 26 тестов: proto, core, config, telemetry, http, metrics
cargo clippy --workspace --all-targets -- -D warnings
cargo fmt --all -- --check
```

Всё сразу (как в CI): `.\tools\ci.ps1` (флаг `-Quick` пропускает медленный
`cargo deny`, `-Strict` делает предупреждения валидатора ошибками).

## 3. Запуск сервера

```powershell
$env:DATABASE_URL='postgres://postgres@127.0.0.1:55432/cipher_talk'
cargo run -p cipher-server
```

Проверка в другом терминале:

```powershell
curl.exe -s http://127.0.0.1:8080/health | ConvertFrom-Json
curl.exe -s http://127.0.0.1:8080/health/ready | ConvertFrom-Json
curl.exe -s http://127.0.0.1:8080/v1/meta | ConvertFrom-Json
```

Ожидаемо: `/health` → `status: ok`, `/v1/meta` → `protocol_version: 1`,
`/health/ready` → `checks.database: up`.

## 4. Миграции

Применяются автоматически при старте (`CIPHER__DB__RUN_MIGRATIONS=true`).
Проверить, что применились и повторный запуск ничего не меняет:

```powershell
psql -d cipher_talk -c "SELECT key, value FROM schema_meta ORDER BY key;"
cargo run -p cipher-server   # второй запуск: в логах "migrations applied", изменений нет
```

Отключить автоприменение: `CIPHER__DB__RUN_MIGRATIONS=false` (например, когда
миграции выполняет отдельная job в CI/CD).

## 5. Docker

```powershell
Copy-Item deploy\.env.example deploy\.env
docker compose -f deploy/docker-compose.yml up --build
```

Проверка: `docker compose ps` — все сервисы `healthy`; `curl http://localhost:8080/health`.

С мониторингом (Prometheus `:9091`, Grafana `:3000`, admin/`cipher_admin`):

```powershell
docker compose -f deploy/docker-compose.yml --profile monitoring up -d
```

Подробности и список алертов — [deploy/monitoring/README.md](deploy/monitoring/README.md).

## 6. Метрики

Метрики слушают отдельный порт (по умолчанию `127.0.0.1:9090`, отключается
`CIPHER__METRICS__BIND=off`). Они не проходят через CORS и лимиты API.

```powershell
curl.exe -s http://127.0.0.1:9090/metrics | Select-String 'cipher_http_requests_total'
```

```
cipher_http_requests_total{method="GET",path="/v1/meta",status="200"} 3
cipher_http_request_duration_seconds_count{method="GET",path="/health",status="200"} 1
```

Метка `path` — шаблон маршрута (`/v1/meta`), а не сырой URL: кардинальность
метрик не растёт от идентификаторов. Персональных данных в метках нет.

## 7. Проверка конфигов без Docker

```powershell
$py='C:\Users\seryu\.dsh\dsh-runtimes\dsh-primary-runtime\dependencies\python\python.exe'
$env:PYTHONPATH='E:\toolchains\pylib'      # pyyaml + jsonschema
$env:PYTHONIOENCODING='utf-8'
& $py tools\validate-configs.py            # 0 ошибок, 2 предупреждения (порты БД в dev)
```

Что проверяется: YAML, схема compose-spec (официальная, кэшируется в
`tools/.cache/`), healthcheck у stateful-сервисов, `depends_on: service_healthy`,
объявленные тома, отсутствие секретов-литералов, состав CI-джоб, многостадийность
и `USER` в Dockerfile. `--strict` превращает предупреждения в ошибки.

## 8. Частые проблемы

| Симптом | Причина | Решение |
|---|---|---|
| `execution of scripts is disabled` | политика PowerShell | `Set-ExecutionPolicy -Scope Process Bypass -Force` |
| `cannot connect to PostgreSQL` | сервер не запущен | `E:\toolchains\start-postgres.ps1` |
| порт 8080 занят | другой процесс | `CIPHER__SERVER__BIND=0.0.0.0:8081` |
| `linker 'x86_64-w64-mingw32-gcc' not found` | mingw не в PATH | выполнить `. E:\toolchains\env.ps1` |
| миграция не применяется | нет прав на `CREATE EXTENSION` | БД должна принадлежать суперпользователю (dev: `postgres`) |
