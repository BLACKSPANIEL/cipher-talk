// Команды сервисных объявлений и панели администрирования.
//
// Права проверяются на сервере через RLS (profiles.is_admin), поэтому
// команды не дублируют проверку: при отсутствии прав PostgREST вернёт 403.

use tauri::State;

use crate::database::models::{AdminCapabilities, AdminMetrics, Announcement, AuditFeedEntry, AuditLog, User};
use crate::error::AppError;
use crate::AppState;

#[tauri::command]
pub async fn list_announcements(
    state: State<'_, AppState>,
) -> Result<Vec<Announcement>, AppError> {
    state.api()?.announcements().await
}

/// Публичные объявления для баннера до и после входа.
#[tauri::command]
pub async fn public_announcements(
    state: State<'_, AppState>,
) -> Result<Vec<Announcement>, AppError> {
    state.api()?.public_announcements().await
}

#[tauri::command]
#[allow(clippy::too_many_arguments)]
pub async fn save_announcement(
    state: State<'_, AppState>,
    id: Option<String>,
    title: String,
    body: String,
    kind: String,
    is_active: bool,
    starts_at: Option<String>,
    ends_at: Option<String>,
    severity: Option<String>,
    target_version: Option<String>,
    min_version: Option<String>,
    download_url: Option<String>,
    platform: Option<String>,
) -> Result<Announcement, AppError> {
    state
        .api()?
        .save_announcement(
            id,
            title,
            body,
            kind,
            is_active,
            starts_at,
            ends_at,
            severity.unwrap_or_else(|| "news".into()),
            target_version,
            min_version,
            download_url,
            platform.unwrap_or_else(|| "all".into()),
        )
        .await
}

#[tauri::command]
pub async fn delete_announcement(
    state: State<'_, AppState>,
    id: String,
) -> Result<(), AppError> {
    state.api()?.delete_announcement(&id).await
}

#[tauri::command]
pub async fn admin_metrics(state: State<'_, AppState>) -> Result<AdminMetrics, AppError> {
    state.api()?.admin_metrics().await
}

#[tauri::command]
pub async fn admin_capabilities(
    state: State<'_, AppState>,
) -> Result<AdminCapabilities, AppError> {
    state.api()?.admin_capabilities().await
}

#[tauri::command]
pub async fn admin_list_users(state: State<'_, AppState>) -> Result<Vec<User>, AppError> {
    state.api()?.admin_users().await
}

#[tauri::command]
pub async fn admin_update_user(
    state: State<'_, AppState>,
    id: String,
    tier: Option<String>,
    role: Option<String>,
) -> Result<User, AppError> {
    state.api()?.admin_update_user(&id, tier, role).await
}

#[tauri::command]
pub async fn admin_set_role(
    state: State<'_, AppState>,
    id: String,
    role: String,
) -> Result<User, AppError> {
    state.api()?.admin_set_role(&id, &role).await
}

#[tauri::command]
pub async fn admin_set_tier(
    state: State<'_, AppState>,
    id: String,
    tier: String,
) -> Result<User, AppError> {
    state.api()?.admin_set_tier(&id, &tier).await
}

#[tauri::command]
pub async fn admin_warn_user(
    state: State<'_, AppState>,
    id: String,
    reason: String,
) -> Result<serde_json::Value, AppError> {
    state.api()?.admin_warn_user(&id, &reason).await
}

#[tauri::command]
pub async fn admin_transfer_owner(
    state: State<'_, AppState>,
    id: String,
    confirm: String,
) -> Result<User, AppError> {
    state.api()?.admin_transfer_owner(&id, &confirm).await
}

#[tauri::command]
pub async fn admin_settings(state: State<'_, AppState>) -> Result<serde_json::Value, AppError> {
    state.api()?.admin_settings().await
}

#[tauri::command]
pub async fn admin_set_setting(
    state: State<'_, AppState>,
    key: String,
    value: serde_json::Value,
) -> Result<serde_json::Value, AppError> {
    state.api()?.admin_set_setting(&key, value).await
}

#[tauri::command]
pub async fn admin_set_ban(
    state: State<'_, AppState>,
    id: String,
    banned: bool,
    reason: Option<String>,
) -> Result<User, AppError> {
    state
        .api()?
        .admin_ban_user(&id, banned, reason.as_deref())
        .await
}

#[tauri::command]
pub async fn admin_set_mute(
    state: State<'_, AppState>,
    id: String,
    minutes: i64,
    reason: Option<String>,
) -> Result<User, AppError> {
    state
        .api()?
        .admin_mute_user(&id, minutes, reason.as_deref())
        .await
}

#[tauri::command]
pub async fn admin_kill_switch(
    state: State<'_, AppState>,
    version: Option<String>,
) -> Result<serde_json::Value, AppError> {
    state.api()?.admin_kill_switch(version.as_deref()).await
}

#[tauri::command]
pub async fn admin_audit_logs(
    state: State<'_, AppState>,
    limit: Option<i64>,
) -> Result<Vec<AuditLog>, AppError> {
    state
        .api()?
        .admin_audit_logs(limit.unwrap_or(100))
        .await
}

#[tauri::command]
#[allow(clippy::too_many_arguments)]
pub async fn admin_audit_feed(
    state: State<'_, AppState>,
    limit: Option<i64>,
    action: Option<String>,
    admin: Option<String>,
    from: Option<String>,
    to: Option<String>,
) -> Result<Vec<AuditFeedEntry>, AppError> {
    state
        .api()?
        .admin_audit_feed(
            limit.unwrap_or(150),
            action.as_deref(),
            admin.as_deref(),
            from.as_deref(),
            to.as_deref(),
        )
        .await
}
