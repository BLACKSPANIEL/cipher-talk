//! Инициализация `tracing`: JSON в продакшене, человекочитаемо в разработке.
//!
//! Правило проекта: в логи не попадают тела сообщений, токены, пароли и ключи.
//! Логируются идентификаторы (`chat_id`, `message_id`), размеры и коды ошибок.

use anyhow::{Context, Result};
use tracing_subscriber::EnvFilter;

use crate::config::{Config, LogFormat};

/// Устанавливает глобальный подписчик `tracing` согласно конфигурации.
///
/// Идемпотентна: повторный вызов возвращает ошибку `try_init`, которую мы
/// игнорируем (полезно в тестах).
pub fn init(config: &Config) -> Result<()> {
    let filter = EnvFilter::try_new(&config.log_filter)
        .with_context(|| format!("invalid log filter {:?}", config.log_filter))?;

    let builder = tracing_subscriber::fmt()
        .with_env_filter(filter)
        .with_target(true)
        .with_file(false)
        .with_line_number(false);

    let result = match config.log_format {
        LogFormat::Json => builder
            .json()
            .flatten_event(true)
            .with_current_span(true)
            .try_init(),
        LogFormat::Pretty => builder.with_ansi(true).try_init(),
    };

    // Повторная инициализация (например, в тестах) — не ошибка.
    if let Err(err) = result {
        tracing::debug!(%err, "tracing subscriber already installed");
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::config::{Environment, LogFormat};
    use std::net::SocketAddr;
    use std::str::FromStr;

    fn config_with_filter(filter: &str) -> Config {
        Config {
            environment: Environment::Development,
            bind: SocketAddr::from_str("127.0.0.1:0").expect("addr"),
            database_url: None,
            db_max_connections: 1,
            run_migrations: false,
            cors_origins: Vec::new(),
            max_body_bytes: 4096,
            log_format: LogFormat::Pretty,
            log_filter: filter.to_owned(),
            features: Vec::new(),
            metrics_bind: None,
        }
    }

    #[test]
    fn invalid_filter_is_rejected() {
        let err = init(&config_with_filter("info,=broken")).expect_err("must fail");
        assert!(err.to_string().contains("invalid log filter"), "{err}");
    }

    #[test]
    fn valid_filter_initializes_or_is_already_set() {
        // Второй вызов в одном процессе не должен падать.
        init(&config_with_filter("warn")).expect("first init");
        init(&config_with_filter("warn")).expect("second init");
    }
}
