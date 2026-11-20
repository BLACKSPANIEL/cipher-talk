//! Интеграционные тесты HTTP-слоя: роутер без TCP-сокета.

use axum::body::Body;
use axum::http::{Request, StatusCode};
use cipher_server::config::{Config, Environment, LogFormat};
use cipher_server::http;
use cipher_server::state::AppState;
use http_body_util::BodyExt;
use tower::ServiceExt;

fn test_config() -> Config {
    Config {
        environment: Environment::Development,
        bind: "127.0.0.1:0".parse().expect("addr"),
        database_url: None,
        db_max_connections: 1,
        run_migrations: false,
        cors_origins: Vec::new(),
        max_body_bytes: 1024 * 1024,
        log_format: LogFormat::Pretty,
        log_filter: "warn".to_owned(),
        features: vec!["health".to_owned()],
        metrics_bind: None,
    }
}

fn test_app() -> axum::Router {
    http::router(AppState::new(test_config(), None, None))
}

async fn get_json(app: axum::Router, uri: &str) -> (StatusCode, serde_json::Value) {
    let response = app
        .oneshot(
            Request::builder()
                .uri(uri)
                .body(Body::empty())
                .expect("request"),
        )
        .await
        .expect("router call");
    let status = response.status();
    let bytes = response
        .into_body()
        .collect()
        .await
        .expect("body")
        .to_bytes();
    let json = serde_json::from_slice(&bytes).expect("json body");
    (status, json)
}

async fn get_text(app: axum::Router, uri: &str) -> (StatusCode, String) {
    let response = app
        .oneshot(
            Request::builder()
                .uri(uri)
                .body(Body::empty())
                .expect("request"),
        )
        .await
        .expect("router call");
    let status = response.status();
    let bytes = response
        .into_body()
        .collect()
        .await
        .expect("body")
        .to_bytes();
    (status, String::from_utf8_lossy(&bytes).into_owned())
}

/// Глобальный recorder можно поставить только один раз на процесс, поэтому
/// тесты делят его через `OnceLock`.
fn shared_metrics() -> &'static cipher_server::metrics::Metrics {
    static METRICS: std::sync::OnceLock<cipher_server::metrics::Metrics> =
        std::sync::OnceLock::new();
    METRICS.get_or_init(|| {
        cipher_server::metrics::init_metrics().expect("install prometheus recorder")
    })
}

#[tokio::test]
async fn metrics_endpoint_counts_requests_by_route_template() {
    let state = AppState::new(test_config(), None, Some(shared_metrics().clone()));

    // Один запрос к /health — метрика должна появиться.
    let (status, _) = get_json(http::router(state.clone()), "/health").await;
    assert_eq!(status, StatusCode::OK);

    let (status, body) = get_text(http::metrics_router(state), "/metrics").await;
    assert_eq!(status, StatusCode::OK);
    assert!(
        body.contains("cipher_http_requests_total"),
        "нет счётчика: {body}"
    );
    assert!(body.contains("path=\"/health\""), "нет метки пути: {body}");
    assert!(
        body.contains("cipher_http_request_duration_seconds"),
        "нет гистограммы задержки: {body}"
    );
}

#[tokio::test]
async fn metrics_endpoint_is_404_when_disabled() {
    let state = AppState::new(test_config(), None, None);
    let (status, _) = get_text(http::metrics_router(state), "/metrics").await;
    assert_eq!(status, StatusCode::NOT_FOUND);
}

#[tokio::test]
async fn health_is_ok_without_database() {
    let (status, body) = get_json(test_app(), "/health").await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(body["status"], "ok");
    assert_eq!(body["protocol_version"], 1);
    assert!(body["uptime_seconds"].is_number());
}

#[tokio::test]
async fn ready_reports_database_not_configured() {
    let (status, body) = get_json(test_app(), "/health/ready").await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(body["status"], "ok");
    assert_eq!(body["checks"]["database"], "not_configured");
}

#[tokio::test]
async fn meta_exposes_protocol_version_and_features() {
    let (status, body) = get_json(test_app(), "/v1/meta").await;
    assert_eq!(status, StatusCode::OK);
    assert_eq!(body["protocol_version"], 1);
    assert_eq!(body["api_prefix"], "/v1");
    assert_eq!(body["product"], "Cipher Talk");
    assert_eq!(body["features"][0], "health");
}

#[tokio::test]
async fn unknown_route_returns_documented_json_error() {
    let (status, body) = get_json(test_app(), "/v1/nope").await;
    assert_eq!(status, StatusCode::NOT_FOUND);
    assert_eq!(body["error"]["code"], "not_found");
    assert!(body["error"]["request_id"].is_string());
}

#[tokio::test]
async fn request_id_header_is_propagated() {
    let response = test_app()
        .oneshot(
            Request::builder()
                .uri("/health")
                .header("x-request-id", "test-correlation-id")
                .body(Body::empty())
                .expect("request"),
        )
        .await
        .expect("router call");

    assert_eq!(response.status(), StatusCode::OK);
    assert_eq!(
        response
            .headers()
            .get("x-request-id")
            .expect("header")
            .to_str()
            .expect("ascii"),
        "test-correlation-id"
    );
}

#[tokio::test]
async fn security_headers_are_set() {
    let response = test_app()
        .oneshot(
            Request::builder()
                .uri("/health")
                .body(Body::empty())
                .expect("request"),
        )
        .await
        .expect("router call");

    assert_eq!(
        response
            .headers()
            .get("x-content-type-options")
            .expect("header"),
        "nosniff"
    );
    assert_eq!(
        response.headers().get("referrer-policy").expect("header"),
        "no-referrer"
    );
}
