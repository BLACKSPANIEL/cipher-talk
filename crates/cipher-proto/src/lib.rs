//! Типы проводного протокола Cipher Talk, общие для сервера и клиентов.
//!
//! Этот крейт не содержит бизнес-логики и не зависит от сети/БД: только
//! сериализуемые структуры, коды ошибок и константы версии. Любое изменение
//! здесь — изменение публичного контракта, оно требует правки `docs/03-api.md`
//! и (при несовместимости) новой версии API.

#![forbid(unsafe_code)]
#![warn(missing_docs)]

use serde::{Deserialize, Serialize};

/// Версия протокола клиент-сервер. Несовместимое изменение — новая версия.
pub const PROTOCOL_VERSION: u16 = 1;

/// Префикс всех REST-роутов.
pub const API_PREFIX: &str = "/v1";

/// Имя продукта, используется в метаданных и User-Agent.
pub const PRODUCT_NAME: &str = "Cipher Talk";

/// Коды ошибок API. Сериализуются в `snake_case`, стабильны между релизами v1.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ErrorCode {
    /// Неверные поля запроса или превышены размеры.
    ValidationFailed,
    /// Нет или просрочен access-токен.
    Unauthenticated,
    /// Неверный email/пароль/код подтверждения.
    InvalidCredentials,
    /// Нет прав на объект.
    Forbidden,
    /// Объект отсутствует **или** нет доступа — намеренно не различаем.
    NotFound,
    /// Конфликт: дубликат email, уже существующий direct-чат.
    Conflict,
    /// Тот же `client_nonce` ещё обрабатывается.
    InFlight,
    /// Данные гостя удалены после истечения срока.
    GuestExpired,
    /// Тело или файл больше лимита.
    PayloadTooLarge,
    /// MIME-тип вне белого списка.
    UnsupportedMedia,
    /// Превышен rate limit.
    RateLimited,
    /// Функция не реализована в этой версии.
    NotImplemented,
    /// БД или Redis недоступны.
    Unavailable,
    /// Внутренняя ошибка сервера.
    Internal,
}

impl ErrorCode {
    /// Код состояния HTTP, соответствующий ошибке.
    pub fn http_status(self) -> u16 {
        match self {
            Self::ValidationFailed => 400,
            Self::Unauthenticated | Self::InvalidCredentials => 401,
            Self::Forbidden => 403,
            Self::NotFound => 404,
            Self::Conflict | Self::InFlight => 409,
            Self::GuestExpired => 410,
            Self::PayloadTooLarge => 413,
            Self::UnsupportedMedia => 422,
            Self::RateLimited => 429,
            Self::NotImplemented => 501,
            Self::Unavailable => 503,
            Self::Internal => 500,
        }
    }

    /// Стабильное строковое представление для логов и метрик.
    pub fn as_str(self) -> &'static str {
        match self {
            Self::ValidationFailed => "validation_failed",
            Self::Unauthenticated => "unauthenticated",
            Self::InvalidCredentials => "invalid_credentials",
            Self::Forbidden => "forbidden",
            Self::NotFound => "not_found",
            Self::Conflict => "conflict",
            Self::InFlight => "in_flight",
            Self::GuestExpired => "guest_expired",
            Self::PayloadTooLarge => "payload_too_large",
            Self::UnsupportedMedia => "unsupported_media",
            Self::RateLimited => "rate_limited",
            Self::NotImplemented => "not_implemented",
            Self::Unavailable => "unavailable",
            Self::Internal => "internal",
        }
    }
}

/// Тело ошибки: `{ "error": { ... } }`.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ApiErrorBody {
    /// Собственно ошибка.
    pub error: ApiError,
}

/// Описание ошибки в ответе.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ApiError {
    /// Стабильный код.
    pub code: ErrorCode,
    /// Человекочитаемое сообщение (для логов и разработчика, не для UI).
    pub message: String,
    /// Дополнительные сведения (например, имя невалидного поля).
    #[serde(skip_serializing_if = "Option::is_none")]
    pub details: Option<serde_json::Value>,
    /// Идентификатор запроса для корреляции с логами.
    pub request_id: String,
}

impl ApiError {
    /// Создаёт ошибку без деталей.
    pub fn new(code: ErrorCode, message: impl Into<String>, request_id: impl Into<String>) -> Self {
        Self {
            code,
            message: message.into(),
            details: None,
            request_id: request_id.into(),
        }
    }

    /// Оборачивает ошибку в тело ответа.
    pub fn into_body(self) -> ApiErrorBody {
        ApiErrorBody { error: self }
    }
}

/// Метаданные сервера: `GET /v1/meta`.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ServerMeta {
    /// Имя продукта.
    pub product: String,
    /// Версия сервера (semver из Cargo).
    pub version: String,
    /// Версия протокола.
    pub protocol_version: u16,
    /// Префикс API.
    pub api_prefix: String,
    /// Включённые возможности (например, `sse`, `calls`).
    pub features: Vec<String>,
}

impl ServerMeta {
    /// Метаданные с версией из крейта сервера.
    pub fn new(version: impl Into<String>, features: Vec<String>) -> Self {
        Self {
            product: PRODUCT_NAME.to_owned(),
            version: version.into(),
            protocol_version: PROTOCOL_VERSION,
            api_prefix: API_PREFIX.to_owned(),
            features,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn protocol_constants_are_stable() {
        assert_eq!(PROTOCOL_VERSION, 1);
        assert_eq!(API_PREFIX, "/v1");
    }

    #[test]
    fn error_codes_map_to_expected_status() {
        assert_eq!(ErrorCode::NotFound.http_status(), 404);
        assert_eq!(ErrorCode::Conflict.http_status(), 409);
        assert_eq!(ErrorCode::RateLimited.http_status(), 429);
        assert_eq!(ErrorCode::Unavailable.http_status(), 503);
        assert_eq!(ErrorCode::Forbidden.as_str(), "forbidden");
    }

    #[test]
    fn error_body_serializes_to_documented_shape() {
        let body = ApiError::new(ErrorCode::ValidationFailed, "bad field", "req-1").into_body();
        let json = serde_json::to_value(&body).expect("serialize");
        assert_eq!(json["error"]["code"], "validation_failed");
        assert_eq!(json["error"]["request_id"], "req-1");
        assert!(json["error"].get("details").is_none());
    }

    #[test]
    fn server_meta_roundtrip() {
        let meta = ServerMeta::new("0.1.0", vec!["calls".into()]);
        let json = serde_json::to_string(&meta).expect("serialize");
        let back: ServerMeta = serde_json::from_str(&json).expect("deserialize");
        assert_eq!(meta, back);
    }
}
