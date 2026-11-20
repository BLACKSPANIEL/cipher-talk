//! Состояние приложения, разделяемое всеми хендлерами.

use std::sync::Arc;
use std::time::{Duration, Instant};

use sqlx::PgPool;

use crate::config::Config;

/// Дешёвая в клонировании обёртка над общим состоянием.
#[derive(Clone)]
pub struct AppState {
    inner: Arc<Inner>,
}

struct Inner {
    config: Config,
    db: Option<PgPool>,
    started_at: Instant,
}

impl AppState {
    /// Создаёт состояние. `db` — `None` для режима без базы.
    pub fn new(config: Config, db: Option<PgPool>) -> Self {
        Self {
            inner: Arc::new(Inner {
                config,
                db,
                started_at: Instant::now(),
            }),
        }
    }

    /// Конфигурация процесса.
    pub fn config(&self) -> &Config {
        &self.inner.config
    }

    /// Пул соединений, если база сконфигурирована.
    pub fn db(&self) -> Option<&PgPool> {
        self.inner.db.as_ref()
    }

    /// Время с момента старта процесса.
    pub fn uptime(&self) -> Duration {
        self.inner.started_at.elapsed()
    }
}

impl std::fmt::Debug for AppState {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("AppState")
            .field("environment", &self.inner.config.environment)
            .field("db", &self.inner.db.is_some())
            .finish_non_exhaustive()
    }
}
