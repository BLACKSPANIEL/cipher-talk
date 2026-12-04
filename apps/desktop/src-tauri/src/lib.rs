mod commands;
mod database;
mod error;

use std::sync::atomic::AtomicBool;
use std::sync::{Arc, Mutex};

use database::supabase::Supabase;
use error::AppError;

/// Общее состояние приложения: клиент Supabase или причина, почему его нет.
pub struct AppState {
    pub api: Option<Arc<Supabase>>,
    pub config_error: Option<String>,
    /// Флаг остановки активной Realtime-подписки.
    pub realtime_stop: Mutex<Option<Arc<AtomicBool>>>,
}

impl AppState {
    pub fn api(&self) -> Result<Arc<Supabase>, AppError> {
        self.api.clone().ok_or_else(|| {
            AppError::Config(
                self.config_error
                    .clone()
                    .unwrap_or_else(|| "нет подключения к Supabase".into()),
            )
        })
    }
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    let (api, config_error) = match Supabase::new() {
        Ok(api) => (Some(Arc::new(api)), None),
        Err(error) => (None, Some(error.to_string())),
    };

    tauri::Builder::default()
        .manage(AppState {
            api,
            config_error,
            realtime_stop: Mutex::new(None),
        })
        .invoke_handler(tauri::generate_handler![
            commands::auth::config_status,
            commands::auth::current_session,
            commands::auth::sign_in,
            commands::auth::sign_up,
            commands::auth::sign_out,
            commands::chat::list_conversations,
            commands::chat::list_messages,
            commands::chat::send_message,
            commands::chat::start_direct_conversation,
            commands::chat::subscribe_messages,
            commands::profile::get_profile,
            commands::profile::update_profile,
            commands::profile::find_user,
            commands::admin::list_announcements,
            commands::admin::save_announcement,
            commands::admin::delete_announcement,
            commands::admin::admin_metrics,
            commands::admin::admin_list_users,
            commands::admin::admin_update_user,
        ])
        .run(tauri::generate_context!())
        .expect("не удалось запустить Cipher Talk");
}
