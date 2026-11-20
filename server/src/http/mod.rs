//! HTTP-слой: сборка роутера, слои middleware, health-пробы.

pub mod health;

use axum::extract::State;
use axum::http::{header, HeaderMap, HeaderName, HeaderValue, Method, Uri};
use axum::response::IntoResponse;
use axum::routing::get;
use axum::{Json, Router};
use cipher_proto::ServerMeta;
use tower_http::cors::{Any, CorsLayer};
use tower_http::limit::RequestBodyLimitLayer;
use tower_http::request_id::{MakeRequestUuid, PropagateRequestIdLayer, SetRequestIdLayer};
use tower_http::set_header::SetResponseHeaderLayer;
use tower_http::trace::TraceLayer;

use crate::config::Config;
use crate::error::{request_id, ApiErrorResponse};
use crate::state::AppState;

const REQUEST_ID_HEADER: &str = "x-request-id";

/// Собирает приложение. Отдельная функция нужна тестам, чтобы проверять роуты
/// без запуска TCP-сервера.
pub fn router(state: AppState) -> Router {
    let config = state.config().clone();

    Router::new()
        .route("/health", get(health::live))
        .route("/health/ready", get(health::ready))
        .route("/v1/meta", get(meta))
        .fallback(fallback)
        .with_state(state)
        .layer(SetResponseHeaderLayer::overriding(
            header::X_CONTENT_TYPE_OPTIONS,
            HeaderValue::from_static("nosniff"),
        ))
        .layer(SetResponseHeaderLayer::overriding(
            header::REFERRER_POLICY,
            HeaderValue::from_static("no-referrer"),
        ))
        .layer(RequestBodyLimitLayer::new(config.max_body_bytes))
        .layer(cors_layer(&config))
        .layer(PropagateRequestIdLayer::new(HeaderName::from_static(
            REQUEST_ID_HEADER,
        )))
        .layer(SetRequestIdLayer::new(
            HeaderName::from_static(REQUEST_ID_HEADER),
            MakeRequestUuid,
        ))
        .layer(TraceLayer::new_for_http())
}

fn cors_layer(config: &Config) -> CorsLayer {
    let layer = CorsLayer::new()
        .allow_methods([
            Method::GET,
            Method::POST,
            Method::PATCH,
            Method::PUT,
            Method::DELETE,
            Method::OPTIONS,
        ])
        .allow_headers([
            header::AUTHORIZATION,
            header::CONTENT_TYPE,
            header::ACCEPT,
            HeaderName::from_static("x-device-id"),
            HeaderName::from_static(REQUEST_ID_HEADER),
        ])
        .expose_headers([HeaderName::from_static(REQUEST_ID_HEADER)]);

    if config.cors_allow_any() {
        // Только dev: в продакшене `validate()` требует явный список.
        layer.allow_origin(Any)
    } else {
        let origins: Vec<HeaderValue> = config
            .cors_origins
            .iter()
            .filter_map(|o| HeaderValue::from_str(o).ok())
            .collect();
        layer.allow_origin(origins)
    }
}

async fn meta(State(state): State<AppState>) -> Json<ServerMeta> {
    Json(ServerMeta::new(
        env!("CARGO_PKG_VERSION"),
        state.config().features.clone(),
    ))
}

async fn fallback(_uri: Uri, headers: HeaderMap) -> impl IntoResponse {
    let id = request_id(&headers);
    tracing::debug!(request_id = %id, "unmatched route");
    ApiErrorResponse::not_found(id)
}
