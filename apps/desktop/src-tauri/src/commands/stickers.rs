// Стикеры: каталог, UGC-паки, загрузка картинок и модерация.
//
// Файлы конвертируются в WebP на клиенте (Canvas API) и приходят сюда уже
// готовыми байтами в base64. Rust проверяет сигнатуру RIFF/WEBP и размер,
// затем кладёт файл в bucket `stickers` и возвращает публичный URL.

use base64::Engine;
use serde_json::Value;
use tauri::State;

use crate::database::models::{Message, Sticker, StickerNotification, StickerPack};
use crate::error::AppError;
use crate::AppState;

#[tauri::command]
pub async fn list_my_sticker_packs(
    state: State<'_, AppState>,
) -> Result<Vec<StickerPack>, AppError> {
    state.api()?.my_sticker_packs().await
}

#[tauri::command]
pub async fn list_official_sticker_packs(
    state: State<'_, AppState>,
) -> Result<Vec<StickerPack>, AppError> {
    state.api()?.official_sticker_packs().await
}

#[tauri::command]
pub async fn search_sticker_packs(
    state: State<'_, AppState>,
    query: Option<String>,
) -> Result<Vec<StickerPack>, AppError> {
    state
        .api()?
        .general_sticker_packs(query.as_deref().unwrap_or(""))
        .await
}

#[tauri::command]
pub async fn list_stickers(
    state: State<'_, AppState>,
    pack_id: String,
    include_all: Option<bool>,
) -> Result<Vec<Sticker>, AppError> {
    state
        .api()?
        .stickers_for_pack(&pack_id, include_all.unwrap_or(false))
        .await
}

#[tauri::command]
pub async fn stickers_by_ids(
    state: State<'_, AppState>,
    ids: Vec<String>,
) -> Result<Vec<Sticker>, AppError> {
    state.api()?.stickers_by_ids(&ids).await
}

#[tauri::command]
pub async fn list_admin_sticker_packs(
    state: State<'_, AppState>,
) -> Result<Vec<StickerPack>, AppError> {
    state.api()?.admin_sticker_packs().await
}

#[tauri::command]
pub async fn list_sticker_moderation(
    state: State<'_, AppState>,
) -> Result<Vec<Sticker>, AppError> {
    state.api()?.sticker_moderation_queue().await
}

#[tauri::command]
pub async fn create_sticker_pack(
    state: State<'_, AppState>,
    name: String,
    cover_url: Option<String>,
) -> Result<StickerPack, AppError> {
    state
        .api()?
        .create_sticker_pack(name.trim(), cover_url.as_deref())
        .await
}

#[tauri::command]
pub async fn update_sticker_pack(
    state: State<'_, AppState>,
    id: String,
    name: Option<String>,
    cover_url: Option<String>,
    is_public: Option<bool>,
) -> Result<StickerPack, AppError> {
    state
        .api()?
        .update_sticker_pack(&id, name.as_deref(), cover_url.as_deref(), is_public)
        .await
}

#[tauri::command]
pub async fn delete_sticker_pack(
    state: State<'_, AppState>,
    id: String,
) -> Result<(), AppError> {
    state.api()?.delete_sticker_pack(&id).await
}

/// Принимает data URL или чистый base64 от Canvas.toDataURL('image/webp').
#[tauri::command]
pub async fn upload_sticker_image(
    state: State<'_, AppState>,
    data: String,
) -> Result<String, AppError> {
    let payload = data
        .split_once(',')
        .map(|(_, tail)| tail)
        .unwrap_or(data.as_str());

    let bytes = base64::engine::general_purpose::STANDARD
        .decode(payload)
        .map_err(|e| AppError::Data(format!("картинка не декодируется: {e}")))?;

    state.api()?.upload_sticker(&bytes).await
}

#[tauri::command]
pub async fn add_sticker_to_pack(
    state: State<'_, AppState>,
    pack_id: String,
    image_url: String,
    title: Option<String>,
) -> Result<Sticker, AppError> {
    state
        .api()?
        .add_sticker_to_pack(&pack_id, &image_url, title.as_deref())
        .await
}

#[tauri::command]
pub async fn moderate_sticker(
    state: State<'_, AppState>,
    id: String,
    approve: bool,
    reason: Option<String>,
) -> Result<Sticker, AppError> {
    state
        .api()?
        .moderate_sticker(&id, approve, reason.as_deref())
        .await
}

#[tauri::command]
pub async fn moderate_sticker_pack(
    state: State<'_, AppState>,
    id: String,
    approve: bool,
    reason: Option<String>,
) -> Result<StickerPack, AppError> {
    state
        .api()?
        .moderate_sticker_pack(&id, approve, reason.as_deref())
        .await
}

#[tauri::command]
pub async fn set_sticker_pack_official(
    state: State<'_, AppState>,
    id: String,
    official: bool,
) -> Result<StickerPack, AppError> {
    state
        .api()?
        .set_sticker_pack_official(&id, official)
        .await
}

#[tauri::command]
pub async fn set_sticker_pack_active(
    state: State<'_, AppState>,
    id: String,
    active: bool,
) -> Result<StickerPack, AppError> {
    state.api()?.set_sticker_pack_active(&id, active).await
}

#[tauri::command]
pub async fn subscribe_sticker_pack(
    state: State<'_, AppState>,
    id: String,
) -> Result<(), AppError> {
    state.api()?.subscribe_sticker_pack(&id).await
}

#[tauri::command]
pub async fn unsubscribe_sticker_pack(
    state: State<'_, AppState>,
    id: String,
) -> Result<(), AppError> {
    state.api()?.unsubscribe_sticker_pack(&id).await
}

#[tauri::command]
pub async fn share_sticker_pack(
    state: State<'_, AppState>,
    pack_id: String,
    conversation_id: String,
) -> Result<Message, AppError> {
    state
        .api()?
        .share_sticker_pack(&pack_id, &conversation_id)
        .await
}

#[tauri::command]
pub async fn send_sticker(
    state: State<'_, AppState>,
    conversation_id: String,
    sticker_id: String,
) -> Result<Message, AppError> {
    state
        .api()?
        .send_sticker(&conversation_id, &sticker_id)
        .await
}

#[tauri::command]
pub async fn ban_sticker_author(
    state: State<'_, AppState>,
    sticker_id: String,
    reason: Option<String>,
) -> Result<Value, AppError> {
    let user = state
        .api()?
        .ban_sticker_author(&sticker_id, reason.as_deref())
        .await?;
    serde_json::to_value(user)
        .map_err(|e| AppError::Data(format!("пользователь не сериализуется: {e}")))
}

#[tauri::command]
pub async fn sticker_notifications(
    state: State<'_, AppState>,
) -> Result<Vec<StickerNotification>, AppError> {
    state.api()?.sticker_notifications().await
}

#[tauri::command]
pub async fn mark_sticker_notifications_read(
    state: State<'_, AppState>,
) -> Result<(), AppError> {
    state.api()?.mark_sticker_notifications_read().await
}
