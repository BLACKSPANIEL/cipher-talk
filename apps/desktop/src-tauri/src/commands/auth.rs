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
    newsletter: Option<bool>,
) -> Result<Option<SessionInfo>, AppError> {
    let api = state.api()?;
    let session = api
        .sign_up(&email, &password, &username, newsletter.unwrap_or(false))
        .await?;

    if session.is_some() {
        // Триггер в базе уже записал username из метаданных, если он свободен.
        // Если имя заняли между проверкой и регистрацией — подбираем суффикс.
        let user = api.ensure_profile().await?;
        if user.username.is_none() {
            if api
                .update_profile(Some(username.clone()), Some("online".into()), Some(username.clone()))
                .await
                .is_err()
            {
                let base: String = username.chars().take(27).collect();
                let suffix = std::time::SystemTime::now()
                    .duration_since(std::time::UNIX_EPOCH)
                    .map(|value| value.subsec_nanos() % 10_000)
                    .unwrap_or(0);
                let _ = api
                    .update_profile(
                        Some(format!("{base}_{suffix:04}")),
                        Some("online".into()),
                        None,
                    )
                    .await;
            }
        }
        let _ = api.touch_presence("online").await;
    }

    Ok(session)
}

#[tauri::command]
pub async fn heartbeat_presence(
    state: State<'_, AppState>,
    status: Option<String>,
) -> Result<(), AppError> {
    let api = state.api()?;
    api.touch_presence(status.as_deref().unwrap_or("online")).await?;
    Ok(())
}

#[tauri::command]
pub async fn newsletter_status(state: State<'_, AppState>) -> Result<bool, AppError> {
    state.api()?.newsletter_subscribed().await
}

#[tauri::command]
pub async fn set_newsletter(
    state: State<'_, AppState>,
    subscribed: bool,
) -> Result<bool, AppError> {
    state.api()?.set_newsletter(subscribed).await
}

#[tauri::command]
pub async fn check_version(
    state: State<'_, AppState>,
    platform: Option<String>,
) -> Result<crate::database::models::VersionCheck, AppError> {
    let platform = platform.unwrap_or_else(|| std::env::consts::OS.to_string());
    state.api()?.version_check(&platform).await
}

#[tauri::command]
pub fn app_info(state: State<'_, AppState>) -> Result<crate::database::models::AppInfo, AppError> {
    Ok(state.api()?.app_info())
}

#[tauri::command]
pub async fn check_connection(
    state: State<'_, AppState>,
) -> Result<crate::database::models::ConnectionStatus, AppError> {
    Ok(state.api()?.check_connection().await)
}

/// Открывает ссылку в системном браузере. Разрешены только http/https.
#[tauri::command]
pub fn open_external(url: String) -> Result<(), AppError> {
    let clean = url.trim();
    if !(clean.starts_with("https://") || clean.starts_with("http://")) {
        return Err(AppError::Config("разрешены только http/https ссылки".into()));
    }

    #[cfg(target_os = "windows")]
    {
        std::process::Command::new("cmd")
            .args(["/C", "start", "", clean])
            .spawn()
            .map_err(|e| AppError::Http(e.to_string()))?;
    }

    #[cfg(not(target_os = "windows"))]
    {
        let opener = if cfg!(target_os = "macos") {
            "open"
        } else {
            "xdg-open"
        };
        std::process::Command::new(opener)
            .arg(clean)
            .spawn()
            .map_err(|e| AppError::Http(e.to_string()))?;
    }

    Ok(())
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

#[tauri::command]
pub async fn sign_out_all(state: State<'_, AppState>) -> Result<(), AppError> {
    if let Ok(mut guard) = state.realtime_stop.lock() {
        if let Some(stop) = guard.take() {
            stop.store(true, std::sync::atomic::Ordering::SeqCst);
        }
    }

    state.api()?.sign_out_global().await
}
