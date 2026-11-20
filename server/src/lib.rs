//! Cipher Talk — сервер.
//!
//! Крейт разделён на библиотеку (всё, что можно протестировать без процесса) и
//! тонкий бинарь (`main.rs`), который только собирает зависимости и запускает
//! сервер. Такое разделение позволяет интеграционным тестам поднимать роутер
//! через `tower::ServiceExt::oneshot` без сокетов и портов.

#![forbid(unsafe_code)]
#![warn(missing_docs)]

pub mod config;
pub mod db;
pub mod error;
pub mod http;
pub mod metrics;
pub mod state;
pub mod telemetry;

pub use config::Config;
pub use state::AppState;
