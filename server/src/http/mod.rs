//! HTTP-слой: сборка роутера, слои middleware, health-пробы, метрики.

pub mod health;

use std::time::Instant;

use axum::extract::{MatchedPath, State};
use axum::http::{header, HeaderMap, HeaderName, HeaderValue, Method, Request, Uri};
use axum::middleware::{self, Next};
use axum::response::{IntoResponse, Response};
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
        .layer(middleware::from_fn(track_metrics))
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

/// Отдельный роутер метрик: он слушает свой порт и не проходит через CORS,
/// лимиты тела и трассировку запросов API.
pub fn metrics_router(state: AppState) -> Router {
    Router::new()
        .route("/metrics", get(metrics_text))
        .with_state(state)
}

async fn metrics_text(State(state): State<AppState>) -> Response {
    match state.metrics() {
        Some(metrics) => (
            [(
                header::CONTENT_TYPE,
                HeaderValue::from_static("text/plain; version=0.0.4; charset=utf-8"),
            )],
            metrics.render(),
        )
            .into_response(),
        None => (axum::http::StatusCode::NOT_FOUND, "metrics are not enabled").into_response(),
    }
}

/// Считает запросы и задержки. Метка `path` — шаблон маршрута, а не сырой URL:
/// иначе кардинальность метрик растёт от каждого `chat_id` в пути.
async fn track_metrics(request: Request<axum::body::Body>, next: Next) -> Response {
    let path = request
        .extensions()
        .get::<MatchedPath>()
        .map(|matched| matched.as_str().to_owned())
        .unwrap_or_else(|| "unmatched".to_owned());
    let method = request.method().clone();
    let started = Instant::now();

    metrics::gauge!("cipher_http_requests_in_flight").increment(1.0);
    let response = next.run(request).await;
    metrics::gauge!("cipher_http_requests_in_flight").decrement(1.0);

    let status = response.status().as_u16().to_string();
    let labels = [
        ("method", method.to_string()),
        ("path", path),
        ("status", status),
    ];
    metrics::counter!("cipher_http_requests_total", &labels).increment(1);
    metrics::histogram!("cipher_http_request_duration_seconds", &labels)
        .record(started.elapsed().as_secs_f64());

    response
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
