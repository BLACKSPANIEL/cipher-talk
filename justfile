# Cipher Talk — dev-команды. Требует `just`: https://github.com/casey/just
set shell := ["pwsh", "-NoProfile", "-Command"]

# Показать список команд
default:
    @just --list

# Собрать всё
build:
    cargo build --workspace

# Запустить сервер локально (нужен .env или переменные окружения)
dev:
    cargo run -p cipher-server

# Все тесты
test:
    cargo test --workspace --all-features

# Быстрая проверка без сборки артефактов
check:
    cargo check --workspace --all-targets

# Форматирование
fmt:
    cargo fmt --all

# Проверка форматирования (как в CI)
fmt-check:
    cargo fmt --all -- --check

# Линт (как в CI)
lint:
    cargo clippy --workspace --all-targets --all-features -- -D warnings

# Уязвимости и лицензии (требует установленного cargo-deny)
deny:
    cargo deny check

# Применить миграции вручную (если сервер не делает этого при старте)
migrate:
    sqlx migrate run --source server/migrations

# Поднять dev-БД, Redis и сервер в контейнерах
docker-up:
    docker compose -f deploy/docker-compose.yml up --build

# Остановить контейнеры и удалить тома
docker-down:
    docker compose -f deploy/docker-compose.yml down -v

# Полная проверка перед коммитом
verify: fmt-check lint test
