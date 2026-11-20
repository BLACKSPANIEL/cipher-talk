//! Единый тип ошибки HTTP-слоя и его отображение в документированный JSON.

use axum::http::{HeaderValue, StatusCode};
use axum::response::{IntoResponse, Response};
use axum::Json;
use cipher_proto::{ApiError, ApiErrorBody, ErrorCode};

/// Идентификатор запроса, который пишется в тело ошибки.
///
/// Берётся из заголовка `x-request-id`, который проставляет `tower-http`;
/// если его нет (юнит-тесты), используется `"unknown"`.
pub fn request_id(headers: &axum::http::HeaderMap) -> String {
    headers
        .get("x-request-id")
        .and_then(|value: &HeaderValue| value.to_str().ok())
        .unwrap_or("unknown")
        .to_owned()
}

/// Ошибка, которую можно вернуть из хендлера.
#[derive(Debug)]
pub struct ApiErrorResponse {
    /// Код ошибки протокола.
    pub code: ErrorCode,
    /// Сообщение для логов.
    pub message: String,
    /// Идентификатор запроса.
    pub request_id: String,
}

impl ApiErrorResponse {
    /// Создаёт ошибку.
    pub fn new(code: ErrorCode, message: impl Into<String>, request_id: impl Into<String>) -> Self {
        Self {
            code,
            message: message.into(),
            request_id: request_id.into(),
        }
    }

    /// Внутренняя ошибка без раскрытия деталей клиенту.
    pub fn internal(request_id: impl Into<String>) -> Self {
        Self::new(ErrorCode::Internal, "internal server error", request_id)
    }

    /// Ошибка «не найдено» для fallback-роута.
    pub fn not_found(request_id: impl Into<String>) -> Self {
        Self::new(ErrorCode::NotFound, "route not found", request_id)
    }
}

impl IntoResponse for ApiErrorResponse {
    fn into_response(self) -> Response {
        let status = StatusCode::from_u16(self.code.http_status())
            .unwrap_or(StatusCode::INTERNAL_SERVER_ERROR);
        if status.is_server_error() {
            tracing::error!(code = self.code.as_str(), request_id = %self.request_id, "{}", self.message);
        } else {
            tracing::debug!(code = self.code.as_str(), request_id = %self.request_id, "{}", self.message);
        }

        let body: ApiErrorBody =
            ApiError::new(self.code, self.message, self.request_id).into_body();
        (status, Json(body)).into_response()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn request_id_is_read_from_header() {
        let mut headers = axum::http::HeaderMap::new();
        headers.insert("x-request-id", HeaderValue::from_static("abc-123"));
        assert_eq!(request_id(&headers), "abc-123");
    }

    #[test]
    fn request_id_falls_back_to_unknown() {
        assert_eq!(request_id(&axum::http::HeaderMap::new()), "unknown");
    }

    #[test]
    fn not_found_maps_to_404() {
        let response = ApiErrorResponse::not_found("r1").into_response();
        assert_eq!(response.status(), StatusCode::NOT_FOUND);
    }

    #[test]
    fn internal_maps_to_500() {
        let response = ApiErrorResponse::internal("r1").into_response();
        assert_eq!(response.status(), StatusCode::INTERNAL_SERVER_ERROR);
    }
}
