// Команды сервисных объявлений и панели администрирования.
//
// Права проверяются на сервере через RLS (profiles.is_admin), поэтому
// команды не дублируют проверку: при отсутствии прав PostgREST вернёт 403.

use tauri::State;

use crate::database::models::{AdminMetrics, Announcement, User};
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
) -> Result<Announcement, AppError> {
    state
        .api()?
        .save_announcement(id, title, body, kind, is_active, starts_at, ends_at)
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
