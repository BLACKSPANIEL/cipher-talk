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
    }
}

fn test_app() -> axum::Router {
    http::router(AppState::new(test_config(), None))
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
