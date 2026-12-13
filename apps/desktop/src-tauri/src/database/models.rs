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
    #[serde(default)]
    pub is_banned: Option<bool>,
    #[serde(default)]
    pub ban_reason: Option<String>,
    #[serde(default)]
    pub muted_until: Option<String>,
    #[serde(default)]
    pub mute_reason: Option<String>,
    #[serde(default)]
    pub last_client_version: Option<String>,
    #[serde(default)]
    pub last_ip: Option<String>,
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
    /// Аватар собеседника в личном чате (для групповых — пусто).
    #[serde(default)]
    pub display_avatar_url: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Message {
    pub id: String,
    pub conversation_id: String,
    pub sender_id: String,
    pub content: String,
    #[serde(default)]
    pub sticker_id: Option<String>,
    #[serde(default)]
    pub reply_to: Option<String>,
    #[serde(default)]
    pub audio_url: Option<String>,
    #[serde(default)]
    pub audio_duration_ms: Option<i64>,
    #[serde(default)]
    pub waveform: Option<serde_json::Value>,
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
    #[serde(default = "default_severity")]
    pub severity: String,
    #[serde(default)]
    pub target_version: Option<String>,
    #[serde(default)]
    pub min_version: Option<String>,
    #[serde(default)]
    pub download_url: Option<String>,
    #[serde(default = "default_platform")]
    pub platform: String,
}

fn default_severity() -> String {
    "news".into()
}

fn default_platform() -> String {
    "all".into()
}

/// Точка графика активности за час.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ActivityPoint {
    pub hour: String,
    pub count: i64,
}

/// Сводка для панели администрирования.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AdminMetrics {
    pub users: i64,
    pub conversations: i64,
    pub messages: i64,
    pub announcements: i64,
    pub active_announcements: i64,
    #[serde(default)]
    pub active_sessions: i64,
    #[serde(default)]
    pub messages_24h: i64,
    #[serde(default)]
    pub new_users_24h: i64,
    #[serde(default)]
    pub open_reports: i64,
    #[serde(default)]
    pub staff: i64,
    #[serde(default)]
    pub activity: Vec<ActivityPoint>,
}

/// Ответ public.check_version().
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct VersionCheck {
    pub status: String,
    pub latest: String,
    #[serde(default)]
    pub min_version: String,
    #[serde(default)]
    pub download_url: String,
    #[serde(default)]
    pub notes: String,
    #[serde(default)]
    pub title: String,
    #[serde(default)]
    pub platform: String,
    #[serde(default)]
    pub current_version: String,
    #[serde(default)]
    pub forced: bool,
    #[serde(default)]
    pub checked_at: Option<String>,
}

/// Запись журнала действий администраторов.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AuditLog {
    pub id: String,
    pub admin_id: Option<String>,
    pub action_type: String,
    pub target_user: Option<String>,
    pub target_id: Option<String>,
    #[serde(default)]
    pub metadata: serde_json::Value,
    pub created_at: Option<String>,
}

/// Человекочитаемая строка журнала (public.audit_feed).
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AuditFeedEntry {
    pub id: String,
    pub created_at: Option<String>,
    pub admin_id: Option<String>,
    #[serde(default)]
    pub admin_username: Option<String>,
    pub action_type: String,
    #[serde(default)]
    pub action_label: String,
    pub target_user: Option<String>,
    #[serde(default)]
    pub target_username: Option<String>,
    pub target_id: Option<String>,
    #[serde(default)]
    pub metadata: serde_json::Value,
    #[serde(default)]
    pub details: Option<String>,
}

/// Матрица прав, которую считает сервер (public.admin_capabilities()).
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AdminCapabilities {
    pub role: String,
    pub weight: i64,
    #[serde(default)]
    pub badge: String,
    #[serde(default)]
    pub is_owner: bool,
    #[serde(default)]
    pub is_staff: bool,
    #[serde(default)]
    pub read_only: bool,
    #[serde(default)]
    pub can_view_admin: bool,
    #[serde(default)]
    pub can_view_users: bool,
    #[serde(default)]
    pub can_manage_users: bool,
    #[serde(default)]
    pub can_ban: bool,
    #[serde(default)]
    pub can_mute: bool,
    #[serde(default)]
    pub can_warn: bool,
    #[serde(default)]
    pub can_change_roles: bool,
    #[serde(default)]
    pub can_manage_sessions: bool,
    #[serde(default)]
    pub can_manage_announcements: bool,
    #[serde(default)]
    pub can_critical_announcements: bool,
    #[serde(default)]
    pub can_manage_reports: bool,
    #[serde(default)]
    pub can_delete_reports: bool,
    #[serde(default)]
    pub can_settings: bool,
    #[serde(default)]
    pub can_kill_switch: bool,
    #[serde(default)]
    pub can_view_audit: bool,
    #[serde(default)]
    pub can_transfer_owner: bool,
    #[serde(default)]
    pub allowed_actions: Vec<String>,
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

/// Пак стикеров из представления `sticker_pack_feed`.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StickerPack {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub author_id: Option<String>,
    #[serde(default)]
    pub author_username: Option<String>,
    #[serde(default)]
    pub is_official: bool,
    #[serde(default)]
    pub is_public: bool,
    #[serde(default)]
    pub is_approved: bool,
    #[serde(default)]
    pub is_active: bool,
    #[serde(default)]
    pub cover_url: Option<String>,
    #[serde(default)]
    pub created_at: Option<String>,
    #[serde(default)]
    pub sticker_count: i64,
    #[serde(default)]
    pub pending_count: i64,
    #[serde(default)]
    pub is_subscribed: bool,
}

/// Стикер: официальный (`code`) или пользовательский (`image_url`).
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Sticker {
    pub id: String,
    #[serde(default)]
    pub pack_id: Option<String>,
    #[serde(default)]
    pub code: Option<String>,
    #[serde(default)]
    pub title: Option<String>,
    pub image_url: String,
    #[serde(default)]
    pub status: String,
    #[serde(default)]
    pub review_note: Option<String>,
    #[serde(default)]
    pub sort_order: i64,
    #[serde(default)]
    pub created_at: Option<String>,
    #[serde(default)]
    pub pack_name: Option<String>,
    #[serde(default)]
    pub author_id: Option<String>,
    #[serde(default)]
    pub author_username: Option<String>,
    #[serde(default)]
    pub is_official: bool,
}

/// Уведомление автору: отклонённый стикер или пак.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StickerNotification {
    pub id: String,
    #[serde(default)]
    pub sticker_id: Option<String>,
    #[serde(default)]
    pub pack_id: Option<String>,
    #[serde(default)]
    pub kind: String,
    pub message: String,
    #[serde(default)]
    pub is_read: bool,
    #[serde(default)]
    pub created_at: Option<String>,
}

/// Обращение пользователя в поддержку.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SupportTicket {
    pub id: String,
    #[serde(default)]
    pub user_id: Option<String>,
    #[serde(default)]
    pub username: Option<String>,
    #[serde(default)]
    pub display_name: Option<String>,
    pub subject: String,
    pub message: String,
    #[serde(default)]
    pub status: String,
    #[serde(default)]
    pub admin_reply: Option<String>,
    #[serde(default)]
    pub created_at: Option<String>,
    #[serde(default)]
    pub updated_at: Option<String>,
}

/// Ответ админа по тикету (уведомление пользователю).
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SupportNotification {
    pub id: String,
    pub ticket_id: String,
    #[serde(default)]
    pub subject: Option<String>,
    pub message: String,
    #[serde(default)]
    pub is_read: bool,
    #[serde(default)]
    pub created_at: Option<String>,
}

/// Кастомная роль, созданная владельцем.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CustomRole {
    pub id: String,
    pub name: String,
    pub weight: i32,
    #[serde(default)]
    pub color: Option<String>,
    #[serde(default)]
    pub permissions: Option<serde_json::Value>,
    #[serde(default)]
    pub created_at: Option<String>,
}
