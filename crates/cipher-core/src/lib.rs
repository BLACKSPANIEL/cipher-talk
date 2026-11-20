//! Криптографическое ядро Cipher Talk.
//!
//! # Состояние
//!
//! Этап 0 — каркас: публичный контракт ошибок и структура модулей. Реализация
//! X3DH и Double Ratchet — этап 3 (`docs/05-plan.md`). Пока модули отсутствуют,
//! зависимые крейты могут использовать только [`CryptoError`] и константы.
//!
//! # Принципы
//!
//! - Никакой сети, БД и времени «изнутри»: `Rng` и `Clock` передаются параметрами,
//!   чтобы тест-векторы были воспроизводимы байт-в-байт.
//! - Секреты обнуляются при `Drop` (`zeroize`), сравнение — constant-time.
//! - Публичный API описан в `docs/04-e2e-protocol.md §12`; отклонение от него
//!   требует правки документа.

#![forbid(unsafe_code)]
#![warn(missing_docs)]

use thiserror::Error;

/// Версия формата криптоконверта, см. `docs/04-e2e-protocol.md §6`.
pub const ENVELOPE_VERSION: u8 = 1;

/// Максимальное число пропущенных сообщений, которые сессия готова «догнать».
pub const MAX_SKIP: u32 = 1000;

/// Длина ключа AEAD (XChaCha20-Poly1305).
pub const AEAD_KEY_LEN: usize = 32;

/// Длина nonce XChaCha20-Poly1305.
pub const AEAD_NONCE_LEN: usize = 24;

/// Длина тега аутентификации Poly1305.
pub const AEAD_TAG_LEN: usize = 16;

/// Длина ключа X25519/Ed25519.
pub const KEY_LEN: usize = 32;

/// Длина подписи Ed25519.
pub const SIGNATURE_LEN: usize = 64;

/// Ошибки криптоядра. Маппятся в [`cipher_proto`]-коды на уровне API.
#[derive(Debug, Error, PartialEq, Eq)]
pub enum CryptoError {
    /// Подпись signed prekey или сообщения неверна.
    #[error("invalid signature")]
    InvalidSignature,
    /// Запрошенный prekey id неизвестен или уже израсходован.
    #[error("unknown prekey")]
    UnknownPrekey,
    /// Разрыв цепочки больше [`MAX_SKIP`] — вероятная DoS-попытка.
    #[error("too many skipped messages")]
    TooManySkipped,
    /// Сообщение уже было расшифровано (повтор).
    #[error("replay detected")]
    ReplayDetected,
    /// Некорректный паддинг открытого текста.
    #[error("bad padding")]
    BadPadding,
    /// Тег AEAD не сошёлся: шифротекст изменён или ключ чужой.
    #[error("decryption failed")]
    DecryptFailed,
    /// Версия конверта не поддерживается.
    #[error("unsupported envelope version: {0}")]
    UnsupportedVersion(u8),
    /// Входные данные неверной длины/формата.
    #[error("malformed input: {0}")]
    Malformed(&'static str),
}

/// Возвращает версию криптопротокола, ожидаемую клиентами этой сборки.
pub fn protocol_version() -> u16 {
    1
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn constants_match_documented_sizes() {
        assert_eq!(KEY_LEN, 32);
        assert_eq!(SIGNATURE_LEN, 64);
        assert_eq!(AEAD_KEY_LEN, 32);
        assert_eq!(AEAD_NONCE_LEN, 24);
        assert_eq!(AEAD_TAG_LEN, 16);
        assert_eq!(MAX_SKIP, 1000);
        assert_eq!(ENVELOPE_VERSION, 1);
    }

    #[test]
    fn errors_render_without_secrets() {
        // В тексте ошибки не должно быть ничего, что может утечь в лог.
        let e = CryptoError::UnsupportedVersion(9);
        assert_eq!(e.to_string(), "unsupported envelope version: 9");
        assert_eq!(CryptoError::ReplayDetected.to_string(), "replay detected");
    }
}
