//! Точка входа сервера Cipher Talk.
//!
//! Поднимает два слушателя: публичный API (REST, позже WebSocket) и отдельный
//! порт метрик. Оба закрываются по SIGINT/SIGTERM.

use anyhow::{Context, Result};
use cipher_server::{config::Config, db, http, metrics, state::AppState, telemetry};
use tokio::net::TcpListener;

#[tokio::main]
async fn main() -> Result<()> {
    // .env нужен только локально; в контейнере переменные приходят из окружения.
    let _ = dotenvy::dotenv();

    let config = Config::from_env().context("invalid configuration")?;
    telemetry::init(&config)?;

    tracing::info!(
        version = env!("CARGO_PKG_VERSION"),
        environment = ?config.environment,
        bind = %config.bind,
        "starting cipher-server"
    );

    // Метрики ставим всегда: метрики должны считаться, даже если порт выключен.
    let metrics = metrics::init_metrics().context("cannot initialise metrics")?;

    let db = db::connect(&config).await?;
    let state = AppState::new(config.clone(), db, Some(metrics));
    let app = http::router(state.clone());

    let listener = TcpListener::bind(config.bind)
        .await
        .with_context(|| format!("cannot bind {}", config.bind))?;
    tracing::info!(addr = %listener.local_addr()?, "listening");

    let api = async {
        axum::serve(listener, app)
            .with_graceful_shutdown(shutdown_signal())
            .await
            .context("api server error")
    };

    let metrics_server = async {
        match config.metrics_bind {
            None => {
                tracing::info!("metrics listener disabled");
                std::future::pending::<Result<()>>().await
            }
            Some(addr) => {
                let listener = TcpListener::bind(addr)
                    .await
                    .with_context(|| format!("cannot bind metrics listener {addr}"))?;
                tracing::info!(addr = %listener.local_addr()?, "metrics listening");
                axum::serve(listener, http::metrics_router(state))
                    .with_graceful_shutdown(shutdown_signal())
                    .await
                    .context("metrics server error")
            }
        }
    };

    tokio::select! {
        result = api => result?,
        result = metrics_server => result?,
    }

    tracing::info!("shutdown complete");
    Ok(())
}

/// Ждёт SIGINT (Ctrl+C) или SIGTERM (docker stop / systemd).
async fn shutdown_signal() {
    let ctrl_c = async {
        if let Err(err) = tokio::signal::ctrl_c().await {
            tracing::error!(%err, "cannot install Ctrl+C handler");
        }
    };

    #[cfg(unix)]
    let terminate = async {
        match tokio::signal::unix::signal(tokio::signal::unix::SignalKind::terminate()) {
            Ok(mut signal) => {
                signal.recv().await;
            }
            Err(err) => tracing::error!(%err, "cannot install SIGTERM handler"),
        }
    };

    #[cfg(not(unix))]
    let terminate = std::future::pending::<()>();

    tokio::select! {
        _ = ctrl_c => tracing::info!("Ctrl+C received, shutting down"),
        _ = terminate => tracing::info!("SIGTERM received, shutting down"),
    }
}
