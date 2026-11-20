//! Конфигурация сервера: только переменные окружения, валидация при старте.

use std::net::SocketAddr;
use std::str::FromStr;

use anyhow::{bail, Context, Result};

/// Окружение, в котором запущен сервер.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Environment {
    /// Локальная разработка и тесты: послабления вроде CORS `*`.
    Development,
    /// Продакшен: строгие проверки, без небезопасных значений по умолчанию.
    Production,
}

impl Environment {
    fn parse(raw: &str) -> Result<Self> {
        match raw.trim().to_ascii_lowercase().as_str() {
            "dev" | "development" | "local" => Ok(Self::Development),
            "prod" | "production" => Ok(Self::Production),
            other => bail!("CIPHER__ENV must be dev|prod, got {other:?}"),
        }
    }

    /// `true` для dev-окружения.
    pub fn is_dev(self) -> bool {
        matches!(self, Self::Development)
    }
}

/// Формат логов.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum LogFormat {
    /// Человекочитаемый, для терминала.
    Pretty,
    /// JSON-строки, для сборщиков логов.
    Json,
}

impl LogFormat {
    fn parse(raw: &str) -> Result<Self> {
        match raw.trim().to_ascii_lowercase().as_str() {
            "pretty" | "text" => Ok(Self::Pretty),
            "json" => Ok(Self::Json),
            other => bail!("CIPHER__LOG__FORMAT must be pretty|json, got {other:?}"),
        }
    }
}

const DEFAULT_LOG_FILTER: &str = "info,cipher_server=debug,tower_http=info";
const DEFAULT_MAX_BODY_BYTES: usize = 1024 * 1024;

/// Полная конфигурация процесса.
#[derive(Debug, Clone)]
pub struct Config {
    /// Окружение.
    pub environment: Environment,
    /// Адрес прослушивания.
    pub bind: SocketAddr,
    /// Строка подключения к PostgreSQL; `None` — сервер работает без БД (только liveness).
    pub database_url: Option<String>,
    /// Размер пула соединений.
    pub db_max_connections: u32,
    /// Применять миграции при старте.
    pub run_migrations: bool,
    /// Разрешённые Origin для CORS; пусто в dev — разрешить любые.
    pub cors_origins: Vec<String>,
    /// Максимальный размер тела REST-запроса в байтах.
    pub max_body_bytes: usize,
    /// Формат логов.
    pub log_format: LogFormat,
    /// Фильтр `tracing`.
    pub log_filter: String,
    /// Включённые возможности, отдаются в `/v1/meta`.
    pub features: Vec<String>,
    /// Адрес отдельного слушателя метрик; `None` — метрики не отдаются.
    pub metrics_bind: Option<SocketAddr>,
}

impl Config {
    /// Читает конфигурацию из окружения и валидирует её.
    ///
    /// Префикс — `CIPHER__`, вложенность — двойное подчёркивание:
    /// `CIPHER__SERVER__BIND`, `CIPHER__LOG__FORMAT`, `CIPHER__DB__MAX_CONNECTIONS`.
    /// Для совместимости с docker-образами принимаются `DATABASE_URL` и `PORT`.
    pub fn from_env() -> Result<Self> {
        let environment = match get("CIPHER__ENV") {
            Some(raw) => Environment::parse(&raw)?,
            None => Environment::Development,
        };

        let bind_raw = get("CIPHER__SERVER__BIND")
            .or_else(|| get("PORT").map(|port| format!("0.0.0.0:{port}")))
            .unwrap_or_else(|| "0.0.0.0:8080".to_owned());
        let bind = SocketAddr::from_str(&bind_raw)
            .with_context(|| format!("invalid listen address {bind_raw:?}"))?;

        let database_url = get("CIPHER__DATABASE_URL").or_else(|| get("DATABASE_URL"));
        let db_max_connections = match get("CIPHER__DB__MAX_CONNECTIONS") {
            Some(raw) => raw
                .parse::<u32>()
                .context("CIPHER__DB__MAX_CONNECTIONS must be u32")?,
            None => 10,
        };
        if db_max_connections == 0 {
            bail!("CIPHER__DB__MAX_CONNECTIONS must be > 0");
        }

        let run_migrations = match get("CIPHER__DB__RUN_MIGRATIONS") {
            Some(raw) => parse_bool(&raw)?,
            None => true,
        };

        let cors_origins = get("CIPHER__CORS__ORIGINS")
            .map(|raw| {
                raw.split(',')
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                    .map(ToOwned::to_owned)
                    .collect::<Vec<_>>()
            })
            .unwrap_or_default();

        let max_body_bytes = match get("CIPHER__HTTP__MAX_BODY_BYTES") {
            Some(raw) => raw
                .parse::<usize>()
                .context("CIPHER__HTTP__MAX_BODY_BYTES must be a byte count")?,
            None => DEFAULT_MAX_BODY_BYTES,
        };
        if max_body_bytes < 1024 {
            bail!("CIPHER__HTTP__MAX_BODY_BYTES must be >= 1024");
        }

        let log_format = match get("CIPHER__LOG__FORMAT") {
            Some(raw) => LogFormat::parse(&raw)?,
            None if environment.is_dev() => LogFormat::Pretty,
            None => LogFormat::Json,
        };
        let log_filter =
            get("CIPHER__LOG__FILTER").unwrap_or_else(|| DEFAULT_LOG_FILTER.to_owned());

        let features = get("CIPHER__FEATURES")
            .map(|raw| {
                raw.split(',')
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                    .map(ToOwned::to_owned)
                    .collect::<Vec<_>>()
            })
            .unwrap_or_default();

        // Метрики по умолчанию слушают только loopback: наружу их отдаёт
        // отдельный сборщик, а не публичный прокси.
        let metrics_bind = match get("CIPHER__METRICS__BIND") {
            Some(raw)
                if matches!(
                    raw.to_ascii_lowercase().as_str(),
                    "off" | "none" | "disabled"
                ) =>
            {
                None
            }
            Some(raw) => Some(
                SocketAddr::from_str(&raw)
                    .with_context(|| format!("invalid metrics address {raw:?}"))?,
            ),
            None => Some(SocketAddr::from_str("127.0.0.1:9090").expect("static address")),
        };

        let config = Self {
            environment,
            bind,
            database_url,
            db_max_connections,
            run_migrations,
            cors_origins,
            max_body_bytes,
            log_format,
            log_filter,
            features,
            metrics_bind,
        };
        config.validate()?;
        Ok(config)
    }

    /// Проверки, без которых конфигурация небезопасна.
    pub fn validate(&self) -> Result<()> {
        if self.log_filter.trim().is_empty() {
            bail!("CIPHER__LOG__FILTER must not be empty");
        }
        if self.environment == Environment::Production {
            if self.database_url.is_none() {
                bail!("DATABASE_URL is required in production");
            }
            if self.cors_origins.is_empty() {
                bail!("CIPHER__CORS__ORIGINS is required in production");
            }
        }
        for origin in &self.cors_origins {
            if origin != "*" && !origin.starts_with("http://") && !origin.starts_with("https://") {
                bail!("CORS origin must be an http(s) URL, got {origin:?}");
            }
        }
        Ok(())
    }

    /// `true`, если CORS разрешает любой Origin (только dev).
    pub fn cors_allow_any(&self) -> bool {
        self.cors_origins.is_empty() && self.environment.is_dev()
    }
}

fn get(key: &str) -> Option<String> {
    std::env::var(key)
        .ok()
        .map(|v| v.trim().to_owned())
        .filter(|v| !v.is_empty())
}

fn parse_bool(raw: &str) -> Result<bool> {
    match raw.trim().to_ascii_lowercase().as_str() {
        "1" | "true" | "yes" | "on" => Ok(true),
        "0" | "false" | "no" | "off" => Ok(false),
        other => bail!("expected boolean, got {other:?}"),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn base() -> Config {
        Config {
            environment: Environment::Development,
            bind: SocketAddr::from_str("127.0.0.1:8080").expect("addr"),
            database_url: None,
            db_max_connections: 10,
            run_migrations: true,
            cors_origins: Vec::new(),
            max_body_bytes: DEFAULT_MAX_BODY_BYTES,
            log_format: LogFormat::Pretty,
            log_filter: DEFAULT_LOG_FILTER.to_owned(),
            features: Vec::new(),
            metrics_bind: Some(SocketAddr::from_str("127.0.0.1:9090").expect("addr")),
        }
    }

    #[test]
    fn dev_config_without_database_is_valid() {
        base().validate().expect("dev config is valid");
    }

    #[test]
    fn production_requires_database_and_cors() {
        let mut cfg = base();
        cfg.environment = Environment::Production;
        let err = cfg.validate().expect_err("must fail");
        assert!(err.to_string().contains("DATABASE_URL"), "{err}");

        cfg.database_url = Some("postgres://localhost/db".into());
        let err = cfg.validate().expect_err("must fail");
        assert!(err.to_string().contains("CORS"), "{err}");

        cfg.cors_origins = vec!["https://cipher.talk".into()];
        cfg.validate().expect("production config is valid");
    }

    #[test]
    fn invalid_cors_origin_is_rejected() {
        let mut cfg = base();
        cfg.cors_origins = vec!["cipher.talk".into()];
        assert!(cfg.validate().is_err());
    }

    #[test]
    fn cors_allow_any_only_in_dev() {
        let cfg = base();
        assert!(cfg.cors_allow_any());

        let mut prod = base();
        prod.environment = Environment::Production;
        prod.database_url = Some("postgres://localhost/db".into());
        prod.cors_origins = vec!["https://cipher.talk".into()];
        assert!(!prod.cors_allow_any());
    }

    #[test]
    fn bool_parser_accepts_common_spellings() {
        assert!(parse_bool("TRUE").expect("true"));
        assert!(parse_bool("on").expect("on"));
        assert!(!parse_bool("0").expect("0"));
        assert!(parse_bool("maybe").is_err());
    }
}
