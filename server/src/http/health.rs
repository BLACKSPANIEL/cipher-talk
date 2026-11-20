//! Пробы живости и готовности.
//!
//! `/health` — liveness: процесс жив и обслуживает HTTP. Не ходит в БД, чтобы
//! не рестартовать контейнер из-за недоступной базы.
//!
//! `/health/ready` — readiness: проверяет зависимости, которые нужны для работы.
//! Возвращает 503, пока БД недоступна, чтобы балансировщик не отправлял трафик.

use axum::extract::State;
use axum::http::StatusCode;
use axum::response::{IntoResponse, Response};
use axum::Json;
use serde::Serialize;

use crate::db;
use crate::state::AppState;

/// Ответ liveness-пробы.
#[derive(Debug, Serialize)]
pub struct LiveResponse {
    /// Всегда `"ok"` при 200.
    pub status: &'static str,
    /// Версия сервера.
    pub version: &'static str,
    /// Версия протокола.
    pub protocol_version: u16,
    /// Секунды с момента старта.
    pub uptime_seconds: u64,
}

/// Ответ readiness-пробы.
#[derive(Debug, Serialize)]
pub struct ReadyResponse {
    /// `"ok"` или `"unavailable"`.
    pub status: &'static str,
    /// Версия сервера.
    pub version: &'static str,
    /// Состояние зависимостей.
    pub checks: Checks,
}

/// Состояние зависимостей.
#[derive(Debug, Serialize)]
pub struct Checks {
    /// `up`, `down` или `not_configured`.
    pub database: &'static str,
}

/// Liveness: не трогает внешние зависимости.
pub async fn live(State(state): State<AppState>) -> Json<LiveResponse> {
    Json(LiveResponse {
        status: "ok",
        version: env!("CARGO_PKG_VERSION"),
        protocol_version: cipher_proto::PROTOCOL_VERSION,
        uptime_seconds: state.uptime().as_secs(),
    })
}

/// Readiness: пингует БД, если она сконфигурирована.
pub async fn ready(State(state): State<AppState>) -> Response {
    let database = match state.db() {
        None => "not_configured",
        Some(pool) => match db::ping(pool).await {
            Ok(()) => "up",
            Err(err) => {
                tracing::warn!(error = %err, "readiness: database ping failed");
                "down"
            }
        },
    };

    let ready = database != "down";
    let body = ReadyResponse {
        status: if ready { "ok" } else { "unavailable" },
        version: env!("CARGO_PKG_VERSION"),
        checks: Checks { database },
    };

    let status = if ready {
        StatusCode::OK
    } else {
        StatusCode::SERVICE_UNAVAILABLE
    };
    (status, Json(body)).into_response()
}
