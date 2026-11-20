//! Метрики Prometheus: реестр, установка глобального recorder и экспозиция.
//!
//! Метрики отдаются отдельным слушателем (по умолчанию `127.0.0.1:9090`), чтобы
//! не открывать их через публичный прокси. Если порт отключён
//! (`CIPHER__METRICS__BIND=off`), recorder всё равно ставится — метрики просто
//! не отдаются, но код не ветвится.
//!
//! Правило приватности: в метках **никогда** не появляется `user_id`, `chat_id`
//! или размер сообщения в открытом виде — только маршрут, метод и статус.

use anyhow::{Context, Result};
use metrics_exporter_prometheus::{PrometheusBuilder, PrometheusHandle};

/// Допустимые границы гистограмм задержки (секунды).
const LATENCY_BUCKETS: [f64; 10] = [0.001, 0.005, 0.01, 0.025, 0.05, 0.1, 0.25, 0.5, 1.0, 2.5];

/// Установленный экспортёр метрик.
#[derive(Clone)]
pub struct Metrics {
    handle: PrometheusHandle,
}

impl Metrics {
    /// Рендерит текущее состояние в формат Prometheus text exposition.
    pub fn render(&self) -> String {
        self.handle.render()
    }
}

impl std::fmt::Debug for Metrics {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.write_str("Metrics(<prometheus>)")
    }
}

/// Ставит глобальный recorder. Вызывать один раз при старте процесса и один раз
/// в тестах (повторный вызов вернёт ошибку — это ожидаемо).
pub fn init_metrics() -> Result<Metrics> {
    let handle = PrometheusBuilder::new()
        .set_buckets(&LATENCY_BUCKETS)
        .context("invalid latency buckets")?
        .install_recorder()
        .context("cannot install prometheus recorder (already installed?)")?;

    tracing::debug!("prometheus recorder installed");
    Ok(Metrics { handle })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn render_is_valid_text_exposition() {
        // Recorder глобальный: если тест запускается вторым, init вернёт ошибку.
        if let Ok(metrics) = init_metrics() {
            metrics::counter!("cipher_test_counter_total").increment(3);
            let text = metrics.render();
            assert!(text.contains("cipher_test_counter_total"), "тело: {text}");
            assert!(text.contains("3"), "тело: {text}");
        }
    }
}
