// Ошибки приложения.
//
// Один enum на все слои: команды Tauri возвращают `Result<T, AppError>`,
// а фронтенд получает готовую русскую строку.

use serde::ser::{Serialize, Serializer};

#[derive(Debug, thiserror::Error)]
pub enum AppError {
    #[error("Не настроено подключение к Supabase: {0}")]
    Config(String),

    #[error("Сеть недоступна: {0}")]
    Http(String),

    #[error("Ошибка API: {0}")]
    Api(String),

    #[error("Сессия истекла — войдите снова")]
    NoSession,

    #[error("Ошибка данных: {0}")]
    Data(String),
}

impl AppError {
    pub fn data(message: impl Into<String>) -> Self {
        Self::Data(message.into())
    }
}

impl Serialize for AppError {
    fn serialize<S: Serializer>(&self, serializer: S) -> Result<S::Ok, S::Error> {
        serializer.serialize_str(&self.to_string())
    }
}
