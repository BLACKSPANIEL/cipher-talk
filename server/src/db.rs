//! Подключение к PostgreSQL и миграции.
//!
//! База опциональна: без `DATABASE_URL` сервер поднимается в режиме «только
//! liveness» — это нужно для проверки каркаса и для контейнеров, где миграции
//! выполняет отдельная job. В продакшене (`CIPHER__ENV=prod`) база обязательна.

use std::time::Duration;

use anyhow::{Context, Result};
use sqlx::postgres::{PgPool, PgPoolOptions};

use crate::config::Config;

const ACQUIRE_TIMEOUT: Duration = Duration::from_secs(5);

/// Подключается к PostgreSQL (если сконфигурирован) и при необходимости
/// применяет миграции. Миграции идемпотентны: повторный запуск — no-op.
pub async fn connect(config: &Config) -> Result<Option<PgPool>> {
    let Some(url) = config.database_url.as_deref() else {
        tracing::warn!("DATABASE_URL is not set: running without database (liveness only)");
        return Ok(None);
    };

    let pool = PgPoolOptions::new()
        .max_connections(config.db_max_connections)
        .acquire_timeout(ACQUIRE_TIMEOUT)
        .connect(url)
        .await
        .context("cannot connect to PostgreSQL")?;

    tracing::info!(
        max_connections = config.db_max_connections,
        "database connected"
    );

    if config.run_migrations {
        sqlx::migrate!("./migrations")
            .run(&pool)
            .await
            .context("database migrations failed")?;
        tracing::info!("migrations applied");
    }

    Ok(Some(pool))
}

/// Проверка живости соединения для readiness-пробы.
pub async fn ping(pool: &PgPool) -> Result<(), sqlx::Error> {
    sqlx::query("SELECT 1").execute(pool).await.map(|_| ())
}

/// Читает значение из `schema_meta` (используется healthcheck-ом и тестами).
pub async fn meta_value(pool: &PgPool, key: &str) -> Result<Option<String>, sqlx::Error> {
    let row: Option<(String,)> = sqlx::query_as("SELECT value FROM schema_meta WHERE key = $1")
        .bind(key)
        .fetch_optional(pool)
        .await?;
    Ok(row.map(|(value,)| value))
}
