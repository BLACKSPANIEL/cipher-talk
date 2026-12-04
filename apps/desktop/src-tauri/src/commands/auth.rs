// Команды авторизации.
//
// Токены остаются в Rust-процессе и на диск в каталог конфигурации;
// фронтенд получает только id и email пользователя.

use tauri::State;

use crate::database::models::{ConfigStatus, SessionInfo};
use crate::error::AppError;
use crate::AppState;

#[tauri::command]
pub fn config_status(state: State<'_, AppState>) -> ConfigStatus {
    match &state.api {
        Some(api) => api.status(),
        None => ConfigStatus {
            configured: false,
            url: String::new(),
            message: state.config_error.clone(),
        },
    }
}

#[tauri::command]
pub async fn current_session(
    state: State<'_, AppState>,
) -> Result<Option<SessionInfo>, AppError> {
    state.api()?.session_info().await
}

#[tauri::command]
pub async fn sign_in(
    state: State<'_, AppState>,
    email: String,
    password: String,
) -> Result<SessionInfo, AppError> {
    let api = state.api()?;
    let session = api.sign_in(&email, &password).await?;
    let _ = api.ensure_profile().await;
    Ok(session)
}

#[tauri::command]
pub async fn sign_up(
    state: State<'_, AppState>,
    email: String,
    password: String,
    username: String,
) -> Result<Option<SessionInfo>, AppError> {
    let api = state.api()?;
    let session = api.sign_up(&email, &password, &username).await?;

    if session.is_some() {
        let _ = api.update_profile(Some(username), Some("online".into())).await;
    }

    Ok(session)
}

#[tauri::command]
pub async fn sign_out(state: State<'_, AppState>) -> Result<(), AppError> {
    // Сначала гасим Realtime: подписка не должна пережить выход.
    if let Ok(mut guard) = state.realtime_stop.lock() {
        if let Some(stop) = guard.take() {
            stop.store(true, std::sync::atomic::Ordering::SeqCst);
        }
    }

    state.api()?.sign_out().await
}
