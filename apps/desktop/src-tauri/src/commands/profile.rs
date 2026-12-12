// Команды профиля.

use tauri::State;

use crate::database::models::User;
use crate::error::AppError;
use crate::AppState;

#[tauri::command]
pub async fn get_profile(state: State<'_, AppState>) -> Result<User, AppError> {
    state.api()?.ensure_profile().await
}

#[tauri::command]
pub async fn update_profile(
    state: State<'_, AppState>,
    username: Option<String>,
    status: Option<String>,
    display_name: Option<String>,
) -> Result<User, AppError> {
    state
        .api()?
        .update_profile(username, status, display_name)
        .await
}

#[tauri::command]
pub async fn set_avatar(
    state: State<'_, AppState>,
    avatar_url: Option<String>,
) -> Result<User, AppError> {
    state.api()?.set_avatar(avatar_url.as_deref()).await
}

#[tauri::command]
pub async fn upload_avatar(
    state: State<'_, AppState>,
    data: String,
) -> Result<String, AppError> {
    use base64::Engine;

    let payload = data
        .split_once(',')
        .map(|(_, tail)| tail)
        .unwrap_or(data.as_str());
    let bytes = base64::engine::general_purpose::STANDARD
        .decode(payload)
        .map_err(|e| AppError::Data(format!("аватар не декодируется: {e}")))?;

    state.api()?.upload_avatar(&bytes).await
}

#[tauri::command]
pub async fn find_user(
    state: State<'_, AppState>,
    username: String,
) -> Result<Option<User>, AppError> {
    state.api()?.find_by_username(&username).await
}

#[tauri::command]
pub async fn get_user(state: State<'_, AppState>, id: String) -> Result<User, AppError> {
    state.api()?.profile(&id).await
}
