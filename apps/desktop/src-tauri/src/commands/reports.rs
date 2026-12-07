// Жалобы на пользователей.
//
// Отправить жалобу может любой вошедший, читать и разбирать — персонал.
// Права проверяет RLS в PostgreSQL, команды лишь вызывают PostgREST.

use tauri::State;

use crate::database::models::UserReport;
use crate::error::AppError;
use crate::AppState;

#[tauri::command]
pub async fn create_report(
    state: State<'_, AppState>,
    reported_id: String,
    conversation_id: Option<String>,
    reason: String,
    details: Option<String>,
) -> Result<UserReport, AppError> {
    state
        .api()?
        .create_report(
            &reported_id,
            conversation_id.as_deref(),
            &reason,
            details.as_deref(),
        )
        .await
}

#[tauri::command]
pub async fn list_reports(state: State<'_, AppState>) -> Result<Vec<UserReport>, AppError> {
    state.api()?.list_reports().await
}

#[tauri::command]
pub async fn update_report(
    state: State<'_, AppState>,
    id: String,
    status: String,
    resolution: Option<String>,
) -> Result<UserReport, AppError> {
    state
        .api()?
        .update_report(&id, &status, resolution.as_deref())
        .await
}
