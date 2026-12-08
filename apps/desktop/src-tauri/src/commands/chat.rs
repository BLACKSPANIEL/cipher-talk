// Команды чатов: список, история, отправка и Realtime-подписка.

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;

use tauri::{AppHandle, State};

use crate::database::models::{Conversation, Message, User};
use crate::database::{realtime, supabase::Supabase};
use crate::error::AppError;
use crate::AppState;

#[tauri::command]
pub async fn list_conversations(
    state: State<'_, AppState>,
) -> Result<Vec<Conversation>, AppError> {
    state.api()?.conversations().await
}

#[tauri::command]
pub async fn list_messages(
    state: State<'_, AppState>,
    conversation_id: String,
) -> Result<Vec<Message>, AppError> {
    state.api()?.messages(&conversation_id).await
}

#[tauri::command]
pub async fn send_message(
    state: State<'_, AppState>,
    conversation_id: String,
    content: String,
) -> Result<Message, AppError> {
    state.api()?.send_message(&conversation_id, &content).await
}

#[tauri::command]
pub async fn start_direct_conversation(
    state: State<'_, AppState>,
    username: String,
) -> Result<Conversation, AppError> {
    state.api()?.start_direct_conversation(&username).await
}

#[tauri::command]
pub async fn search_profiles(
    state: State<'_, AppState>,
    query: String,
) -> Result<Vec<User>, AppError> {
    state.api()?.search_profiles(&query).await
}

#[tauri::command]
pub async fn clear_conversation(
    state: State<'_, AppState>,
    conversation_id: String,
) -> Result<(), AppError> {
    state.api()?.clear_conversation(&conversation_id).await
}

#[tauri::command]
pub async fn leave_conversation(
    state: State<'_, AppState>,
    conversation_id: String,
) -> Result<(), AppError> {
    state.api()?.leave_conversation(&conversation_id).await
}

#[tauri::command]
pub async fn block_user(
    state: State<'_, AppState>,
    user_id: String,
) -> Result<(), AppError> {
    state.api()?.block_user(&user_id).await
}

#[tauri::command]
pub async fn unblock_user(
    state: State<'_, AppState>,
    user_id: String,
) -> Result<(), AppError> {
    state.api()?.unblock_user(&user_id).await
}

#[tauri::command]
pub async fn subscribe_messages(
    app: AppHandle,
    state: State<'_, AppState>,
    conversation_id: String,
) -> Result<(), AppError> {
    let api: Arc<Supabase> = state.api()?;
    let (ws_base, token) = api.realtime_params().await?;
    let anon_key = api.anon_key().to_string();

    // Останавливаем предыдущую подписку, чтобы не держать лишние соединения.
    let stop = Arc::new(AtomicBool::new(false));
    {
        let mut guard = state
            .realtime_stop
            .lock()
            .map_err(|_| AppError::Data("состояние Realtime заблокировано".into()))?;

        if let Some(previous) = guard.replace(stop.clone()) {
            previous.store(true, Ordering::SeqCst);
        }
    }

    tauri::async_runtime::spawn(realtime::subscribe(
        app,
        ws_base,
        anon_key,
        token,
        conversation_id,
        stop,
    ));

    Ok(())
}
