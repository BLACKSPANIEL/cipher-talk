// Команды поддержки и кастомных ролей.
//
// Права проверяетPostgreSQL через RLS и security definer RPC: фронтенд
// лишь скрывает недоступные действия.

use tauri::State;

use crate::database::models::{CustomRole, SupportNotification, SupportTicket, User};
use crate::error::AppError;
use crate::AppState;

#[tauri::command]
pub async fn create_support_ticket(
    state: State<'_, AppState>,
    subject: String,
    message: String,
) -> Result<SupportTicket, AppError> {
    if subject.trim().is_empty() || message.trim().is_empty() {
        return Err(AppError::Data("Заполните тему и сообщение".into()));
    }
    if subject.trim().chars().count() > 120 || message.trim().chars().count() > 8000 {
        return Err(AppError::Data("Слишком длинное обращение".into()));
    }
    state.api()?.create_support_ticket(&subject, &message).await
}

#[tauri::command]
pub async fn my_support_tickets(
    state: State<'_, AppState>,
) -> Result<Vec<SupportTicket>, AppError> {
    state.api()?.my_support_tickets().await
}

#[tauri::command]
pub async fn my_support_notifications(
    state: State<'_, AppState>,
) -> Result<Vec<SupportNotification>, AppError> {
    state.api()?.my_support_notifications().await
}

#[tauri::command]
pub async fn admin_support_tickets(
    state: State<'_, AppState>,
    status: Option<String>,
) -> Result<Vec<SupportTicket>, AppError> {
    state.api()?.admin_support_tickets(status.as_deref()).await
}

#[tauri::command]
pub async fn admin_support_ticket_update(
    state: State<'_, AppState>,
    ticket_id: String,
    status: Option<String>,
    reply: Option<String>,
) -> Result<SupportTicket, AppError> {
    if reply.as_deref().map(|value| value.trim().chars().count() > 8000).unwrap_or(false) {
        return Err(AppError::Data("Ответ слишком длинный".into()));
    }
    state
        .api()?
        .admin_support_ticket_update(&ticket_id, status.as_deref(), reply.as_deref())
        .await
}

#[tauri::command]
pub async fn admin_custom_roles(state: State<'_, AppState>) -> Result<Vec<CustomRole>, AppError> {
    state.api()?.admin_custom_roles().await
}

#[tauri::command]
pub async fn admin_create_custom_role(
    state: State<'_, AppState>,
    name: String,
    weight: i32,
    color: String,
    permissions: serde_json::Value,
) -> Result<CustomRole, AppError> {
    if !(0..=99).contains(&weight) {
        return Err(AppError::Data("Вес должен быть от 0 до 99".into()));
    }
    state
        .api()?
        .admin_create_custom_role(&name, weight, &color, permissions)
        .await
}

#[tauri::command]
pub async fn admin_assign_custom_role(
    state: State<'_, AppState>,
    user_id: String,
    role_id: String,
) -> Result<User, AppError> {
    state.api()?.admin_assign_custom_role(&user_id, &role_id).await
}

#[tauri::command]
pub async fn admin_delete_custom_role(
    state: State<'_, AppState>,
    role_id: String,
) -> Result<(), AppError> {
    state.api()?.admin_delete_custom_role(&role_id).await
}
