// Модели данных, совпадающие с колонками Supabase.
//
// Имена полей — snake_case, как в PostgREST, поэтому JSON
// десериализуется без промежуточных DTO.

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct User {
    pub id: String,
    pub username: Option<String>,
    pub display_name: Option<String>,
    pub avatar_url: Option<String>,
    pub status: Option<String>,
    pub tier: Option<String>,
    pub role: Option<String>,
    pub is_admin: Option<bool>,
    pub created_at: Option<String>,
    pub last_seen_at: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Participant {
    pub user_id: String,
    pub joined_at: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Conversation {
    pub id: String,
    #[serde(default)]
    pub is_group: bool,
    pub title: Option<String>,
    pub created_at: Option<String>,
    #[serde(default)]
    pub participants: Vec<Participant>,
    #[serde(default)]
    pub last_message: Option<Message>,
    #[serde(default)]
    pub display_title: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Message {
    pub id: String,
    pub conversation_id: String,
    pub sender_id: String,
    pub content: String,
    pub created_at: Option<String>,
    #[serde(default)]
    pub sender_name: Option<String>,
    #[serde(default)]
    pub pending: bool,
    #[serde(default)]
    pub failed: bool,
}

/// Сессия, которую видит фронтенд (без токенов).
#[derive(Debug, Clone, Serialize)]
pub struct SessionInfo {
    pub user_id: String,
    pub email: Option<String>,
}

/// Состояние конфигурации для экрана настройки.
#[derive(Debug, Clone, Serialize)]
pub struct ConfigStatus {
    pub configured: bool,
    pub url: String,
    pub message: Option<String>,
}

/// Сервисное объявление: тех.работы, обновление, инцидент или обычная новость.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Announcement {
    pub id: String,
    pub title: String,
    pub body: String,
    pub kind: String,
    #[serde(default)]
    pub is_active: bool,
    pub starts_at: Option<String>,
    pub ends_at: Option<String>,
    pub created_by: Option<String>,
    pub created_at: Option<String>,
    pub updated_at: Option<String>,
}

/// Сводка для панели администрирования.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AdminMetrics {
    pub users: i64,
    pub conversations: i64,
    pub messages: i64,
    pub announcements: i64,
    pub active_announcements: i64,
}

/// Результат живой проверки соединения из настроек.
#[derive(Debug, Clone, Serialize)]
pub struct ConnectionStatus {
    pub ok: bool,
    pub status: u16,
    pub latency_ms: u64,
    pub url: String,
    pub message: Option<String>,
}

/// Сведения о клиенте для экрана «О приложении».
#[derive(Debug, Clone, Serialize)]
pub struct AppInfo {
    pub version: String,
    pub platform: String,
    pub site_url: String,
    pub download_url: String,
    pub supabase_url: String,
}

/// Короткий профиль в жалобе: кто пожаловался и на кого.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ReportProfile {
    pub username: Option<String>,
    pub display_name: Option<String>,
    pub avatar_url: Option<String>,
}

/// Жалоба пользователя. Вложенные профили приходят из PostgREST.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct UserReport {
    pub id: String,
    pub reporter_id: String,
    pub reported_id: String,
    pub conversation_id: Option<String>,
    pub reason: String,
    pub details: Option<String>,
    pub status: String,
    pub resolution: Option<String>,
    pub reviewed_by: Option<String>,
    pub reviewed_at: Option<String>,
    pub created_at: Option<String>,
    #[serde(default)]
    pub reporter: Option<ReportProfile>,
    #[serde(default)]
    pub reported: Option<ReportProfile>,
}
