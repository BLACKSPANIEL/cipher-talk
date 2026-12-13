// HTTP-клиент Supabase для desktop-клиента.
//
// Здесь собраны:
//   * загрузка конфигурации из .env;
//   * хранение сессии в файле конфигурации;
//   * автообновление access token;
//   * обёртки над Auth и PostgREST.
//
// Все сетевые вызовы возвращают `Result<T, AppError>`, чтобы команды
// Tauri могли отдать ошибку фронтенду без паники.

use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::{SystemTime, UNIX_EPOCH};

use reqwest::{Method, StatusCode};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use tokio::sync::RwLock;

use crate::database::models::{
    AdminCapabilities, AdminMetrics, Announcement, AppInfo, AuditFeedEntry, AuditLog,
    ConnectionStatus, Conversation, CustomRole, Message, Participant, SessionInfo, Sticker,
    StickerNotification, StickerPack, SupportNotification, SupportTicket, User, UserReport,
    VersionCheck,
};
use crate::error::AppError;

const SESSION_FILE: &str = "session.json";

/// Берёт значение из окружения (включая .env), иначе — встроенное при сборке.
///
/// Публичный publishable/anon key можно безопасно встроить в клиент: доступ
/// к данным всё равно ограничен RLS. Переменные окружения по-прежнему
/// переопределяют встроенные значения — удобно для разработки.
fn config_value(name: &str, embedded: Option<&'static str>) -> Option<String> {
    std::env::var(name)
        .ok()
        .map(|value| value.trim().to_string())
        .filter(|value| !value.is_empty())
        .or_else(|| {
            embedded
                .map(|value| value.trim().to_string())
                .filter(|value| !value.is_empty())
        })
}

/// Приводит email-префикс к допустимому username: `[a-z0-9_]{3,32}`.
fn sanitize_username(raw: &str) -> String {
    let mut cleaned: String = raw
        .trim()
        .to_ascii_lowercase()
        .chars()
        .map(|c| if c.is_ascii_alphanumeric() || c == '_' { c } else { '_' })
        .collect();

    cleaned = cleaned.trim_matches('_').to_string();

    if cleaned.len() < 3 {
        cleaned = format!("user_{cleaned}");
    }

    cleaned.chars().take(32).collect()
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Session {
    pub access_token: String,
    pub refresh_token: String,
    pub expires_at: i64,
    pub user_id: String,
    pub email: Option<String>,
}

#[derive(Debug, Deserialize)]
struct TokenResponse {
    access_token: Option<String>,
    refresh_token: Option<String>,
    expires_in: Option<i64>,
    user: Option<AuthUser>,
}

#[derive(Debug, Deserialize)]
struct AuthUser {
    id: String,
    email: Option<String>,
}

pub struct Supabase {
    http: reqwest::Client,
    pub url: String,
    anon_key: String,
    session_path: PathBuf,
    session: RwLock<Option<Session>>,
    loaded: AtomicBool,
}

impl Supabase {
    pub fn new() -> Result<Self, AppError> {
        // .env ищем рядом с exe, в %APPDATA%\CipherTalk, в текущем каталоге
        // и на уровень выше (src-tauri -> apps/desktop).
        if let Ok(exe) = std::env::current_exe() {
            if let Some(dir) = exe.parent() {
                dotenvy::from_path(dir.join(".env")).ok();
            }
        }
        if let Some(dir) = dirs::config_dir() {
            dotenvy::from_path(dir.join("CipherTalk").join(".env")).ok();
        }
        dotenvy::dotenv().ok();
        dotenvy::from_filename("../.env").ok();

        let url = config_value("SUPABASE_URL", option_env!("SUPABASE_URL"))
            .ok_or_else(|| AppError::Config("не задан SUPABASE_URL в .env".into()))?
            .trim_end_matches('/')
            .to_string();

        let anon_key = config_value("SUPABASE_ANON_KEY", option_env!("SUPABASE_ANON_KEY"))
            .ok_or_else(|| AppError::Config("не задан SUPABASE_ANON_KEY в .env".into()))?;

        let http = reqwest::Client::builder()
            .timeout(std::time::Duration::from_secs(25))
            .user_agent("CipherTalkDesktop/1.0")
            .build()
            .map_err(|e| AppError::Http(e.to_string()))?;

        let base = dirs::config_dir()
            .unwrap_or_else(std::env::temp_dir)
            .join("CipherTalk");

        Ok(Self {
            http,
            url,
            anon_key,
            session_path: base.join(SESSION_FILE),
            session: RwLock::new(None),
            loaded: AtomicBool::new(false),
        })
    }

    pub fn status(&self) -> crate::database::models::ConfigStatus {
        crate::database::models::ConfigStatus {
            configured: true,
            url: self.url.clone(),
            message: None,
        }
    }

    // -----------------------------------------------------------------------
    // Сессия
    // -----------------------------------------------------------------------

    async fn ensure_loaded(&self) {
        if self.loaded.swap(true, Ordering::SeqCst) {
            return;
        }

        let raw = match tokio::fs::read_to_string(&self.session_path).await {
            Ok(value) => value,
            Err(_) => return,
        };

        if let Ok(session) = serde_json::from_str::<Session>(&raw) {
            *self.session.write().await = Some(session);
        }
    }

    async fn persist(&self, session: &Session) -> Result<(), AppError> {
        if let Some(dir) = self.session_path.parent() {
            tokio::fs::create_dir_all(dir)
                .await
                .map_err(|e| AppError::Data(format!("не удалось создать каталог сессии: {e}")))?;
        }

        let raw = serde_json::to_string_pretty(session)
            .map_err(|e| AppError::Data(format!("сессия не сериализуется: {e}")))?;

        tokio::fs::write(&self.session_path, raw)
            .await
            .map_err(|e| AppError::Data(format!("не удалось сохранить сессию: {e}")))
    }

    async fn clear_session(&self) {
        *self.session.write().await = None;
        let _ = tokio::fs::remove_file(&self.session_path).await;
    }

    pub async fn session_info(&self) -> Result<Option<SessionInfo>, AppError> {
        self.ensure_loaded().await;

        let guard = self.session.read().await;
        Ok(guard.as_ref().map(|s| SessionInfo {
            user_id: s.user_id.clone(),
            email: s.email.clone(),
        }))
    }

    pub async fn require_user_id(&self) -> Result<String, AppError> {
        self.ensure_loaded().await;
        let guard = self.session.read().await;
        guard
            .as_ref()
            .map(|s| s.user_id.clone())
            .ok_or(AppError::NoSession)
    }

    async fn access_token(&self) -> Result<String, AppError> {
        self.ensure_loaded().await;

        let current = {
            let guard = self.session.read().await;
            guard.clone().ok_or(AppError::NoSession)?
        };

        if current.expires_at > now_secs() + 30 {
            return Ok(current.access_token);
        }

        let refreshed = self.refresh(&current.refresh_token).await?;
        Ok(refreshed.access_token)
    }

    async fn refresh(&self, refresh_token: &str) -> Result<Session, AppError> {
        let response = self
            .http
            .post(format!("{}/auth/v1/token?grant_type=refresh_token", self.url))
            .header("apikey", &self.anon_key)
            .json(&json!({ "refresh_token": refresh_token }))
            .send()
            .await
            .map_err(|e| AppError::Http(e.to_string()))?;

        let status = response.status();
        let text = response.text().await.unwrap_or_default();

        if !status.is_success() {
            // Refresh token отклонён: сессия больше не действительна.
            // Возвращаем NoSession, чтобы клиент показал «Сессия истекла»
            // и вернул пользователя на экран входа.
            self.clear_session().await;
            return Err(AppError::NoSession);
        }

        let parsed: TokenResponse = serde_json::from_str(&text)
            .map_err(|e| AppError::Data(format!("ответ refresh не разобран: {e}")))?;

        let session = self.session_from_token(parsed)?;
        *self.session.write().await = Some(session.clone());
        self.persist(&session).await?;
        Ok(session)
    }

    fn session_from_token(&self, token: TokenResponse) -> Result<Session, AppError> {
        let access_token = token
            .access_token
            .ok_or_else(|| AppError::Api("сервер не вернул access_token".into()))?;
        let refresh_token = token
            .refresh_token
            .ok_or_else(|| AppError::Api("сервер не вернул refresh_token".into()))?;
        let user = token
            .user
            .ok_or_else(|| AppError::Api("сервер не вернул пользователя".into()))?;

        Ok(Session {
            access_token,
            refresh_token,
            expires_at: now_secs() + token.expires_in.unwrap_or(3600),
            user_id: user.id,
            email: user.email,
        })
    }

    // -----------------------------------------------------------------------
    // Auth
    // -----------------------------------------------------------------------

    pub async fn sign_in(&self, email: &str, password: &str) -> Result<SessionInfo, AppError> {
        let response = self
            .http
            .post(format!("{}/auth/v1/token?grant_type=password", self.url))
            .header("apikey", &self.anon_key)
            .json(&json!({ "email": email.trim(), "password": password }))
            .send()
            .await
            .map_err(|e| AppError::Http(e.to_string()))?;

        let status = response.status();
        let text = response.text().await.unwrap_or_default();

        if !status.is_success() {
            return Err(AppError::Api(friendly_auth_error(&text)));
        }

        let parsed: TokenResponse = serde_json::from_str(&text)
            .map_err(|e| AppError::Data(format!("ответ входа не разобран: {e}")))?;

        let session = self.session_from_token(parsed)?;
        *self.session.write().await = Some(session.clone());
        self.persist(&session).await?;

        // Отмечаем пользователя в сети сразу после входа. Ошибку не
        // пробрасываем: вход важнее отметки присутствия.
        let _ = self.touch_presence("online").await;

        Ok(SessionInfo {
            user_id: session.user_id,
            email: session.email,
        })
    }

    /// Возвращает Some(session), если подтверждение email отключено.
    pub async fn sign_up(
        &self,
        email: &str,
        password: &str,
        username: &str,
        newsletter: bool,
    ) -> Result<Option<SessionInfo>, AppError> {
        let response = self
            .http
            .post(format!("{}/auth/v1/signup", self.url))
            .header("apikey", &self.anon_key)
            .json(&json!({
                "email": email.trim(),
                "password": password,
                "data": {
                    "username": username.trim(),
                    "display_name": username.trim(),
                    "newsletter": newsletter
                }
            }))
            .send()
            .await
            .map_err(|e| AppError::Http(e.to_string()))?;

        let status = response.status();
        let text = response.text().await.unwrap_or_default();

        if !status.is_success() {
            return Err(AppError::Api(friendly_auth_error(&text)));
        }

        let parsed: TokenResponse = serde_json::from_str(&text)
            .map_err(|e| AppError::Data(format!("ответ регистрации не разобран: {e}")))?;

        if parsed.access_token.is_none() {
            // Нужно подтверждение email.
            return Ok(None);
        }

        let session = self.session_from_token(parsed)?;
        *self.session.write().await = Some(session.clone());
        self.persist(&session).await?;
        let _ = self.touch_presence("online").await;

        Ok(Some(SessionInfo {
            user_id: session.user_id,
            email: session.email,
        }))
    }

    pub async fn sign_out(&self) -> Result<(), AppError> {
        self.sign_out_scope(false).await
    }

    /// Завершает все сессии аккаунта, включая текущую.
    pub async fn sign_out_global(&self) -> Result<(), AppError> {
        self.sign_out_scope(true).await
    }

    async fn sign_out_scope(&self, global: bool) -> Result<(), AppError> {
        // Сначала честно гасим присутствие, пока сессия ещё жива.
        let _ = self.touch_presence("offline").await;

        if let Ok(token) = self.access_token().await {
            let url = if global {
                format!("{}/auth/v1/logout?scope=global", self.url)
            } else {
                format!("{}/auth/v1/logout", self.url)
            };
            let _ = self
                .http
                .post(url)
                .header("apikey", &self.anon_key)
                .bearer_auth(token)
                .send()
                .await;
        }

        self.clear_session().await;
        Ok(())
    }

    // -----------------------------------------------------------------------
    // PostgREST
    // -----------------------------------------------------------------------

    async fn request(
        &self,
        method: Method,
        path: &str,
        body: Option<Value>,
        prefer: Option<&str>,
    ) -> Result<Value, AppError> {
        let token = self.access_token().await?;
        let url = format!("{}{}", self.url, path);

        let mut builder = self
            .http
            .request(method.clone(), &url)
            .header("apikey", &self.anon_key)
            .header("x-client-version", env!("CARGO_PKG_VERSION"))
            .header("x-client-platform", std::env::consts::OS)
            .bearer_auth(&token);

        if let Some(prefer) = prefer {
            builder = builder.header("Prefer", prefer);
        }

        if let Some(body) = &body {
            builder = builder.json(body);
        }

        let response = builder
            .send()
            .await
            .map_err(|e| AppError::Http(e.to_string()))?;

        let status = response.status();
        let text = response.text().await.unwrap_or_default();

        // Access token мог истечь между проверкой и запросом.
        if status == StatusCode::UNAUTHORIZED {
            let refresh_token = {
                let guard = self.session.read().await;
                guard.as_ref().map(|s| s.refresh_token.clone())
            };

            if let Some(refresh_token) = refresh_token {
                self.refresh(&refresh_token).await?;

                let token = self.access_token().await?;
                let mut retry = self
                    .http
                    .request(method, &url)
                    .header("apikey", &self.anon_key)
                    .header("x-client-version", env!("CARGO_PKG_VERSION"))
                    .header("x-client-platform", std::env::consts::OS)
                    .bearer_auth(token);

                if let Some(prefer) = prefer {
                    retry = retry.header("Prefer", prefer);
                }
                if let Some(body) = body {
                    retry = retry.json(&body);
                }

                let response = retry
                    .send()
                    .await
                    .map_err(|e| AppError::Http(e.to_string()))?;

                let status = response.status();
                let text = response.text().await.unwrap_or_default();

                if status == StatusCode::UNAUTHORIZED {
                    self.clear_session().await;
                    return Err(AppError::NoSession);
                }

                return parse_response(status, &text);
            }
        }

        parse_response(status, &text)
    }

    async fn get(&self, path: &str) -> Result<Value, AppError> {
        self.request(Method::GET, path, None, None).await
    }

    async fn post(&self, path: &str, body: Value, prefer: &str) -> Result<Value, AppError> {
        self.request(Method::POST, path, Some(body), Some(prefer))
            .await
    }

    async fn patch(&self, path: &str, body: Value, prefer: &str) -> Result<Value, AppError> {
        self.request(Method::PATCH, path, Some(body), Some(prefer))
            .await
    }

    async fn delete(&self, path: &str, prefer: &str) -> Result<Value, AppError> {
        self.request(Method::DELETE, path, None, Some(prefer)).await
    }

    /// GET без пользовательского токена: только публичный apikey.
    ///
    /// Нужен для объявлений и проверки username до входа, когда access
    /// token ещё не существует.
    async fn public_get(&self, path: &str) -> Result<Value, AppError> {
        let response = self
            .http
            .get(format!("{}{}", self.url, path))
            .header("apikey", &self.anon_key)
            .header("x-client-version", env!("CARGO_PKG_VERSION"))
            .header("x-client-platform", std::env::consts::OS)
            .send()
            .await
            .map_err(|e| AppError::Http(e.to_string()))?;

        let status = response.status();
        let text = response.text().await.unwrap_or_default();
        parse_response(status, &text)
    }

    /// POST к RPC без пользовательского токена.
    async fn public_post(&self, path: &str, body: Value) -> Result<Value, AppError> {
        let response = self
            .http
            .post(format!("{}{}", self.url, path))
            .header("apikey", &self.anon_key)
            .header("x-client-version", env!("CARGO_PKG_VERSION"))
            .header("x-client-platform", std::env::consts::OS)
            .json(&body)
            .send()
            .await
            .map_err(|e| AppError::Http(e.to_string()))?;

        let status = response.status();
        let text = response.text().await.unwrap_or_default();
        parse_response(status, &text)
    }

    // -----------------------------------------------------------------------
    // Профили
    // -----------------------------------------------------------------------

    pub async fn profile(&self, user_id: &str) -> Result<User, AppError> {
        let path = format!("/rest/v1/profiles?id=eq.{user_id}&select=*");
        let value = self.get(&path).await?;

        let users: Vec<User> = serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("профиль не разобран: {e}")))?;

        users
            .into_iter()
            .next()
            .ok_or_else(|| AppError::Data("профиль не найден".into()))
    }

    pub async fn ensure_profile(&self) -> Result<User, AppError> {
        let user_id = self.require_user_id().await?;

        match self.profile(&user_id).await {
            Ok(user) => Ok(user),
            Err(_) => {
                let email = {
                    let guard = self.session.read().await;
                    guard.as_ref().and_then(|s| s.email.clone())
                };
                let fallback = email
                    .as_deref()
                    .and_then(|e| e.split('@').next())
                    .map(sanitize_username)
                    .unwrap_or_else(|| "user".to_string());

                let created = json!({
                    "id": user_id,
                    "display_name": fallback.clone(),
                    "username": fallback,
                    "status": "online"
                });

                let value = self
                    .post(
                        "/rest/v1/profiles",
                        created,
                        "resolution=merge-duplicates,return=representation",
                    )
                    .await?;

                let users: Vec<User> = serde_json::from_value(value)
                    .map_err(|e| AppError::Data(format!("профиль не разобран: {e}")))?;

                users
                    .into_iter()
                    .next()
                    .ok_or_else(|| AppError::Data("не удалось создать профиль".into()))
            }
        }
    }

    pub async fn update_profile(
        &self,
        username: Option<String>,
        status: Option<String>,
        display_name: Option<String>,
    ) -> Result<User, AppError> {
        let user_id = self.require_user_id().await?;

        let mut body = serde_json::Map::new();
        if let Some(username) = username {
            body.insert("username".into(), Value::String(username));
        }
        if let Some(status) = status {
            body.insert("status".into(), Value::String(status));
        }
        if let Some(display_name) = display_name {
            body.insert("display_name".into(), Value::String(display_name));
        }

        let value = self
            .patch(
                &format!("/rest/v1/profiles?id=eq.{user_id}"),
                Value::Object(body),
                "return=representation",
            )
            .await?;

        let users: Vec<User> = serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("профиль не разобран: {e}")))?;

        users
            .into_iter()
            .next()
            .ok_or_else(|| AppError::Data("не удалось обновить профиль".into()))
    }

    pub async fn set_avatar(&self, avatar_url: Option<&str>) -> Result<User, AppError> {
        let user_id = self.require_user_id().await?;

        let value = self
            .patch(
                &format!("/rest/v1/profiles?id=eq.{user_id}"),
                json!({ "avatar_url": avatar_url }),
                "return=representation",
            )
            .await?;

        let users: Vec<User> = serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("профиль не разобран: {e}")))?;

        users
            .into_iter()
            .next()
            .ok_or_else(|| AppError::Data("не удалось обновить аватар".into()))
    }

    /// Загружает WebP-аватар в bucket `avatars` и возвращает публичный URL.
    pub async fn upload_avatar(&self, bytes: &[u8]) -> Result<String, AppError> {
        if bytes.len() < 12 || &bytes[0..4] != b"RIFF" || &bytes[8..12] != b"WEBP" {
            return Err(AppError::Data("Аватар должен быть WebP".into()));
        }
        if bytes.len() > 1024 * 1024 {
            return Err(AppError::Data("Аватар больше 1 МБ".into()));
        }

        let user_id = self.require_user_id().await?;
        let token = self.access_token().await?;
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or(0);
        let path = format!("user_{user_id}/{nanos}.webp");

        let response = self
            .http
            .post(format!("{}/storage/v1/object/avatars/{path}", self.url))
            .header("apikey", &self.anon_key)
            .bearer_auth(token)
            .header("Content-Type", "image/webp")
            .header("x-upsert", "true")
            .body(bytes.to_vec())
            .send()
            .await
            .map_err(|e| AppError::Http(e.to_string()))?;

        let status = response.status();
        let text = response.text().await.unwrap_or_default();
        if !status.is_success() {
            return Err(AppError::Api(format_error(status, &text)));
        }

        Ok(format!(
            "{}/storage/v1/object/public/avatars/{path}",
            self.url
        ))
    }

    /// Отмечает текущего пользователя в сети. Вызывается при входе и по таймеру.
    pub async fn touch_presence(&self, status: &str) -> Result<Value, AppError> {
        self.post(
            "/rest/v1/rpc/touch_presence",
            json!({ "p_status": status }),
            "return=representation",
        )
        .await
    }

    /// Проверяет, свободен ли username, не требуя входа.
    pub async fn username_available(&self, username: &str) -> Result<bool, AppError> {
        let value = self
            .public_post(
                "/rest/v1/rpc/username_available",
                json!({ "p_username": username }),
            )
            .await?;

        Ok(value.as_bool().unwrap_or(false))
    }

    /// Подписан ли текущий пользователь на рассылку.
    pub async fn newsletter_subscribed(&self) -> Result<bool, AppError> {
        let value = self.get("/rest/v1/rpc/newsletter_subscribed").await?;
        Ok(value.as_bool().unwrap_or(false))
    }

    /// Включает или выключает подписку текущего пользователя.
    pub async fn set_newsletter(&self, subscribed: bool) -> Result<bool, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/set_newsletter",
                json!({ "p_subscribed": subscribed }),
                "return=representation",
            )
            .await?;

        Ok(value.as_bool().unwrap_or(subscribed))
    }

    /// Живая проверка соединения для экрана настроек.
    pub async fn check_connection(&self) -> ConnectionStatus {
        let started = std::time::Instant::now();
        let result = self.public_get("/rest/v1/").await;
        let latency_ms = started.elapsed().as_millis().min(u64::MAX as u128) as u64;

        match result {
            Ok(_) => ConnectionStatus {
                ok: true,
                status: 200,
                latency_ms,
                url: self.url.clone(),
                message: None,
            },
            Err(error) => ConnectionStatus {
                ok: false,
                status: 0,
                latency_ms,
                url: self.url.clone(),
                message: Some(error.to_string()),
            },
        }
    }

    /// Сведения о клиенте для экрана «О приложении».
    pub fn app_info(&self) -> AppInfo {
        AppInfo {
            version: env!("CARGO_PKG_VERSION").to_string(),
            platform: std::env::consts::OS.to_string(),
            site_url: "https://cipher-talk-sigma.vercel.app/".into(),
            download_url: "https://cipher-talk-sigma.vercel.app/download/".into(),
            supabase_url: self.url.clone(),
        }
    }

    /// Отправляет жалобу на пользователя от имени текущей сессии.
    pub async fn create_report(
        &self,
        reported_id: &str,
        conversation_id: Option<&str>,
        reason: &str,
        details: Option<&str>,
    ) -> Result<UserReport, AppError> {
        let reporter_id = self.require_user_id().await?;
        if reporter_id == reported_id {
            return Err(AppError::Config("нельзя пожаловаться на себя".into()));
        }

        let value = self
            .post(
                "/rest/v1/user_reports",
                json!({
                    "reporter_id": reporter_id,
                    "reported_id": reported_id,
                    "conversation_id": conversation_id,
                    "reason": reason,
                    "details": details,
                }),
                "return=representation",
            )
            .await?;

        let rows: Vec<UserReport> = serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("жалоба не разобрана: {e}")))?;

        rows.into_iter()
            .next()
            .ok_or_else(|| AppError::Data("сервер не вернул жалобу".into()))
    }

    /// Список жалоб для панели администрирования.
    pub async fn list_reports(&self) -> Result<Vec<UserReport>, AppError> {
        let value = self
            .get(
                "/rest/v1/user_reports?select=*,reporter:profiles!user_reports_reporter_id_fkey(username,display_name,avatar_url),reported:profiles!user_reports_reported_id_fkey(username,display_name,avatar_url)&order=created_at.desc",
            )
            .await?;

        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("жалобы не разобраны: {e}")))
    }

    /// Меняет статус жалобы и сохраняет комментарий проверяющего.
    pub async fn update_report(
        &self,
        id: &str,
        status: &str,
        resolution: Option<&str>,
    ) -> Result<UserReport, AppError> {
        let path = format!("/rest/v1/user_reports?id=eq.{}", urlencoding::encode(id));
        let value = self
            .patch(
                &path,
                json!({ "status": status, "resolution": resolution }),
                "return=representation",
            )
            .await?;

        let rows: Vec<UserReport> = serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("жалоба не разобрана: {e}")))?;

        rows.into_iter()
            .next()
            .ok_or_else(|| AppError::Data("жалоба не найдена".into()))
    }

    pub async fn find_by_username(&self, username: &str) -> Result<Option<User>, AppError> {
        let clean = username.trim().trim_start_matches('@').to_lowercase();
        let path = format!(
            "/rest/v1/profiles?username=eq.{}&select=*",
            urlencoding::encode(&clean)
        );
        let value = self.get(&path).await?;

        let users: Vec<User> = serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("профиль не разобран: {e}")))?;

        Ok(users.into_iter().next())
    }

    pub async fn profiles(&self, ids: &[String]) -> Result<Vec<User>, AppError> {
        if ids.is_empty() {
            return Ok(Vec::new());
        }

        let list = ids
            .iter()
            .map(|id| urlencoding::encode(id).to_string())
            .collect::<Vec<_>>()
            .join(",");

        let value = self
            .get(&format!(
                "/rest/v1/profiles?id=in.({list})&select=id,username,display_name,avatar_url,status,tier,role,is_admin,last_seen_at"
            ))
            .await?;

        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("профили не разобраны: {e}")))
    }

    // -----------------------------------------------------------------------
    // Чаты
    // -----------------------------------------------------------------------

    pub async fn conversations(&self) -> Result<Vec<Conversation>, AppError> {
        use std::collections::{BTreeSet, HashMap};

        let user_id = self.require_user_id().await?;

        // Важно: фильтр conversation_participants.user_id=eq.меня в вложенном
        // ресурсе PostgREST сужает и сами вложенные строки, поэтому в списке
        // оставался только я. Сначала получаем id чатов, затем всех участников.
        let mine = self
            .get(&format!(
                "/rest/v1/conversation_participants?select=conversation_id&user_id=eq.{user_id}"
            ))
            .await?;
        let rows: Vec<serde_json::Value> = serde_json::from_value(mine)
            .map_err(|e| AppError::Data(format!("участники не разобраны: {e}")))?;
        let conversation_ids: Vec<String> = rows
            .into_iter()
            .filter_map(|row| {
                row.get("conversation_id")
                    .and_then(serde_json::Value::as_str)
                    .map(str::to_string)
            })
            .collect::<BTreeSet<_>>()
            .into_iter()
            .collect();

        if conversation_ids.is_empty() {
            return Ok(Vec::new());
        }
        let ids = conversation_ids.join(",");

        let mut conversations: Vec<Conversation> = serde_json::from_value(
            self.get(&format!(
                "/rest/v1/conversations?select=id,is_group,title,created_at&id=in.({ids})&order=created_at.desc"
            ))
            .await?,
        )
        .map_err(|e| AppError::Data(format!("чаты не разобраны: {e}")))?;

        let participant_rows: Vec<serde_json::Value> = serde_json::from_value(
            self.get(&format!(
                "/rest/v1/conversation_participants?select=conversation_id,user_id,joined_at&conversation_id=in.({ids})"
            ))
            .await?,
        )
        .unwrap_or_default();

        let mut participants: HashMap<String, Vec<Participant>> = HashMap::new();
        let mut participant_ids: BTreeSet<String> = BTreeSet::new();
        for row in participant_rows {
            let Some(conversation_id) = row
                .get("conversation_id")
                .and_then(serde_json::Value::as_str)
                .map(str::to_string)
            else {
                continue;
            };
            let Some(user_id) = row
                .get("user_id")
                .and_then(serde_json::Value::as_str)
                .map(str::to_string)
            else {
                continue;
            };
            participant_ids.insert(user_id.clone());
            participants.entry(conversation_id).or_default().push(Participant {
                user_id,
                joined_at: row
                    .get("joined_at")
                    .and_then(serde_json::Value::as_str)
                    .map(str::to_string),
            });
        }

        let users = self
            .profiles(&participant_ids.into_iter().collect::<Vec<_>>())
            .await
            .unwrap_or_default();

        struct Peer {
            name: String,
            avatar: Option<String>,
        }
        let peers: HashMap<String, Peer> = users
            .into_iter()
            .map(|u| {
                let name = u
                    .display_name
                    .as_deref()
                    .map(str::trim)
                    .filter(|value| !value.is_empty())
                    .map(str::to_string)
                    .or_else(|| u.username.clone().map(|name| format!("@{name}")))
                    .unwrap_or_else(|| "Без имени".into());
                (u.id, Peer { name, avatar: u.avatar_url })
            })
            .collect();

        let last_messages = self
            .get(&format!(
                "/rest/v1/messages?conversation_id=in.({ids})&select=*&order=created_at.desc"
            ))
            .await
            .ok()
            .and_then(|value| serde_json::from_value::<Vec<Message>>(value).ok())
            .unwrap_or_default();

        let mut last_by_conversation: HashMap<String, Message> = HashMap::new();
        for message in last_messages {
            last_by_conversation
                .entry(message.conversation_id.clone())
                .or_insert(message);
        }

        for conversation in &mut conversations {
            conversation.participants = participants
                .remove(&conversation.id)
                .unwrap_or_default();
            conversation.last_message = last_by_conversation.get(&conversation.id).cloned();

            if conversation.is_group {
                conversation.display_title = conversation
                    .title
                    .clone()
                    .unwrap_or_else(|| "Группа".into());
                conversation.display_avatar_url = None;
            } else {
                let peer_id = conversation
                    .participants
                    .iter()
                    .map(|p| p.user_id.clone())
                    .find(|id| id != &user_id);
                let peer = peer_id.as_deref().and_then(|id| peers.get(id));
                conversation.display_title = peer
                    .map(|p| p.name.clone())
                    .unwrap_or_else(|| conversation.title.clone().unwrap_or_else(|| "Чат".into()));
                conversation.display_avatar_url = peer.and_then(|p| p.avatar.clone());
            }
        }

        Ok(conversations)
    }

    /// Поиск собеседников по username или отображаемому имени.
    pub async fn search_profiles(&self, query: &str) -> Result<Vec<User>, AppError> {
        let term: String = query
            .trim()
            .chars()
            .filter(|ch| !matches!(ch, ',' | '(' | ')' | '*' | '"' | '\\'))
            .take(64)
            .collect();

        if term.chars().count() < 3 {
            return Ok(Vec::new());
        }

        let encoded = urlencoding::encode(&term);
        let path = format!(
            "/rest/v1/profiles?select=id,username,display_name,avatar_url,status,tier,role,is_admin,last_seen_at\
&or=(username.ilike.*{encoded}*,display_name.ilike.*{encoded}*)&limit=10"
        );

        let value = self.get(&path).await?;
        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("поиск не разобран: {e}")))
    }

    pub async fn start_direct_conversation(
        &self,
        username: &str,
    ) -> Result<Conversation, AppError> {
        let me = self.require_user_id().await?;

        let target = self
            .find_by_username(username)
            .await?
            .ok_or_else(|| AppError::Data(format!("Пользователь @{username} не найден")))?;

        if target.id == me {
            return Err(AppError::Data("Нельзя начать чат с самим собой".into()));
        }

        let existing = self.conversations().await?.into_iter().find(|c| {
            !c.is_group
                && c.participants
                    .iter()
                    .map(|p| p.user_id.clone())
                    .collect::<std::collections::BTreeSet<_>>()
                    == [me.clone(), target.id.clone()]
                        .into_iter()
                        .collect::<std::collections::BTreeSet<_>>()
        });

        if let Some(conversation) = existing {
            return Ok(conversation);
        }

        let created = self
            .post(
                "/rest/v1/conversations",
                json!({ "is_group": false }),
                "return=representation",
            )
            .await?;

        let mut conversations: Vec<Conversation> = serde_json::from_value(created)
            .map_err(|e| AppError::Data(format!("чат не разобран: {e}")))?;

        let mut conversation = conversations
            .pop()
            .ok_or_else(|| AppError::Data("не удалось создать чат".into()))?;

        self.post(
            "/rest/v1/conversation_participants",
            json!([
                { "conversation_id": conversation.id, "user_id": me },
                { "conversation_id": conversation.id, "user_id": target.id }
            ]),
            "return=minimal",
        )
        .await?;

        conversation.participants = vec![
            crate::database::models::Participant {
                user_id: me,
                joined_at: None,
            },
            crate::database::models::Participant {
                user_id: target.id.clone(),
                joined_at: None,
            },
        ];
        conversation.display_title = target
            .display_name
            .as_deref()
            .map(str::trim)
            .filter(|value| !value.is_empty())
            .map(str::to_string)
            .or_else(|| target.username.clone().map(|name| format!("@{name}")))
            .unwrap_or_else(|| "Чат".into());

        Ok(conversation)
    }

    pub async fn messages(&self, conversation_id: &str) -> Result<Vec<Message>, AppError> {
        let path = format!(
            "/rest/v1/messages?conversation_id=eq.{}&select=*&order=created_at.asc&limit=500",
            urlencoding::encode(conversation_id)
        );

        let value = self.get(&path).await?;
        let mut messages: Vec<Message> = serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("сообщения не разобраны: {e}")))?;

        if messages.is_empty() {
            return Ok(messages);
        }

        let ids: Vec<String> = messages
            .iter()
            .map(|m| m.sender_id.clone())
            .collect::<std::collections::BTreeSet<_>>()
            .into_iter()
            .collect();

        let users = self.profiles(&ids).await.unwrap_or_default();
        let names: std::collections::HashMap<String, String> = users
            .into_iter()
            .map(|u| {
                let label = u
                    .display_name
                    .as_deref()
                    .map(str::trim)
                    .filter(|value| !value.is_empty())
                    .map(str::to_string)
                    .or_else(|| u.username.clone())
                    .unwrap_or_else(|| "Участник".into());
                (u.id, label)
            })
            .collect();

        for message in &mut messages {
            message.sender_name = names.get(&message.sender_id).cloned();
        }

        Ok(messages)
    }

    /// Очистить историю чата для себя.
    pub async fn delete_message(&self, message_id: &str) -> Result<(), AppError> {
        self.post(
            "/rest/v1/rpc/delete_message",
            json!({ "p_message": message_id }),
            "return=minimal",
        )
        .await
        .map(|_| ())
    }

    pub async fn clear_conversation(&self, conversation_id: &str) -> Result<(), AppError> {
        self.post(
            "/rest/v1/rpc/clear_conversation",
            json!({ "p_conversation": conversation_id }),
            "return=minimal",
        )
        .await
        .map(|_| ())
    }

    /// Удаление чата у себя: своя строка участника удаляется.
    pub async fn leave_conversation(&self, conversation_id: &str) -> Result<(), AppError> {
        self.post(
            "/rest/v1/rpc/leave_conversation",
            json!({ "p_conversation": conversation_id }),
            "return=minimal",
        )
        .await
        .map(|_| ())
    }

    pub async fn block_user(&self, user_id: &str) -> Result<(), AppError> {
        self.post(
            "/rest/v1/rpc/block_user",
            json!({ "p_user": user_id }),
            "return=minimal",
        )
        .await
        .map(|_| ())
    }

    pub async fn unblock_user(&self, user_id: &str) -> Result<(), AppError> {
        self.post(
            "/rest/v1/rpc/unblock_user",
            json!({ "p_user": user_id }),
            "return=minimal",
        )
        .await
        .map(|_| ())
    }

    pub async fn send_message(
        &self,
        conversation_id: &str,
        content: &str,
        reply_to: Option<&str>,
    ) -> Result<Message, AppError> {
        let me = self.require_user_id().await?;
        let text = content.trim();

        if text.is_empty() {
            return Err(AppError::Data("Сообщение пустое".into()));
        }

        let value = self
            .post(
                "/rest/v1/messages",
                json!({
                    "conversation_id": conversation_id,
                    "sender_id": me,
                    "content": text,
                    "reply_to": reply_to,
                }),
                "return=representation",
            )
            .await?;

        let mut messages: Vec<Message> = serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("сообщение не разобрано: {e}")))?;

        let mut message = messages
            .pop()
            .ok_or_else(|| AppError::Data("сервер не вернул сообщение".into()))?;

        message.sender_name = self
            .profile(&me)
            .await
            .ok()
            .and_then(|p| p.username);

        Ok(message)
    }

    // -----------------------------------------------------------------------
    // Объявления и администрирование
    // -----------------------------------------------------------------------

    /// Объявления, видимые текущему пользователю.
    ///
    /// RLS отдаёт обычным пользователям только активные объявления в окне
    /// показа, а администраторам — все, включая черновики и истёкшие.
    pub async fn announcements(&self) -> Result<Vec<Announcement>, AppError> {
        let value = self
            .get("/rest/v1/announcements?select=*&order=starts_at.desc")
            .await?;

        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("объявления не разобраны: {e}")))
    }

    /// Публичные объявления без входа: нужны на экране авторизации.
    ///
    /// RLS отдаёт только активные записи в окне показа, поэтому фильтровать
    /// на клиенте не нужно. Администраторские черновики сюда не попадают.
    pub async fn public_announcements(&self) -> Result<Vec<Announcement>, AppError> {
        let value = self
            .public_get("/rest/v1/announcements?select=*&order=starts_at.desc")
            .await?;

        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("объявления не разобраны: {e}")))
    }

    /// Создаёт или обновляет объявление. Доступно только администраторам (RLS).
    #[allow(clippy::too_many_arguments)]
    pub async fn save_announcement(
        &self,
        id: Option<String>,
        title: String,
        body: String,
        kind: String,
        is_active: bool,
        starts_at: Option<String>,
        ends_at: Option<String>,
        severity: String,
        target_version: Option<String>,
        min_version: Option<String>,
        download_url: Option<String>,
        platform: String,
    ) -> Result<Announcement, AppError> {
        let mut payload = serde_json::Map::new();
        payload.insert("title".into(), Value::String(title));
        payload.insert("body".into(), Value::String(body));
        payload.insert("kind".into(), Value::String(kind));
        payload.insert("is_active".into(), Value::Bool(is_active));
        payload.insert("severity".into(), Value::String(severity));
        payload.insert("platform".into(), Value::String(platform));

        match target_version.filter(|value| !value.trim().is_empty()) {
            Some(value) => {
                payload.insert("target_version".into(), Value::String(value));
            }
            None => {
                payload.insert("target_version".into(), Value::Null);
            }
        }

        match min_version.filter(|value| !value.trim().is_empty()) {
            Some(value) => {
                payload.insert("min_version".into(), Value::String(value));
            }
            None => {
                payload.insert("min_version".into(), Value::Null);
            }
        }

        match download_url.filter(|value| !value.trim().is_empty()) {
            Some(value) => {
                payload.insert("download_url".into(), Value::String(value));
            }
            None => {
                payload.insert("download_url".into(), Value::Null);
            }
        }

        if let Some(starts_at) = starts_at.filter(|v| !v.trim().is_empty()) {
            payload.insert("starts_at".into(), Value::String(starts_at));
        }

        if let Some(ends_at) = ends_at {
            if ends_at.trim().is_empty() {
                payload.insert("ends_at".into(), Value::Null);
            } else {
                payload.insert("ends_at".into(), Value::String(ends_at));
            }
        }

        let value = match id {
            Some(id) => {
                self.patch(
                    &format!("/rest/v1/announcements?id=eq.{}", urlencoding::encode(&id)),
                    Value::Object(payload),
                    "return=representation",
                )
                .await?
            }
            None => {
                self.post(
                    "/rest/v1/announcements",
                    Value::Object(payload),
                    "return=representation",
                )
                .await?
            }
        };

        let mut rows: Vec<Announcement> = serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("объявление не разобрано: {e}")))?;

        rows.pop()
            .ok_or_else(|| AppError::Data("сервер не вернул объявление".into()))
    }

    pub async fn delete_announcement(&self, id: &str) -> Result<(), AppError> {
        self.delete(
            &format!("/rest/v1/announcements?id=eq.{}", urlencoding::encode(id)),
            "return=minimal",
        )
        .await?;
        Ok(())
    }

    pub async fn admin_metrics(&self) -> Result<AdminMetrics, AppError> {
        let value = self.get("/rest/v1/rpc/admin_metrics").await?;
        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("метрики не разобраны: {e}")))
    }

    pub async fn admin_users(&self) -> Result<Vec<User>, AppError> {
        let value = self
            .get(
                "/rest/v1/profiles?select=id,username,display_name,avatar_url,status,tier,role,is_admin,created_at,last_seen_at,is_banned,ban_reason,muted_until,mute_reason,last_client_version,last_ip\
&order=created_at.desc",
            )
            .await?;

        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("пользователи не разобраны: {e}")))
    }

    /// Матрица прав текущего сотрудника. Считается на сервере, клиент её только
    /// отображает — обойти проверки в RPC всё равно нельзя.
    pub async fn admin_capabilities(&self) -> Result<AdminCapabilities, AppError> {
        let value = self.get("/rest/v1/rpc/admin_capabilities").await?;
        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("матрица прав не разобрана: {e}")))
    }

    pub async fn admin_set_role(&self, id: &str, role: &str) -> Result<User, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/admin_set_role",
                json!({ "p_user": id, "p_role": role }),
                "return=representation",
            )
            .await?;

        parse_user_value(value, "не удалось изменить роль")
    }

    pub async fn admin_set_tier(&self, id: &str, tier: &str) -> Result<User, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/admin_set_tier",
                json!({ "p_user": id, "p_tier": tier }),
                "return=representation",
            )
            .await?;

        parse_user_value(value, "не удалось изменить уровень")
    }

    /// Совместимость со старым вызовом: роль и уровень меняются разными RPC.
    pub async fn admin_update_user(
        &self,
        id: &str,
        tier: Option<String>,
        role: Option<String>,
    ) -> Result<User, AppError> {
        let mut current: Option<User> = None;

        if let Some(role) = role {
            current = Some(self.admin_set_role(id, &role).await?);
        }
        if let Some(tier) = tier {
            current = Some(self.admin_set_tier(id, &tier).await?);
        }

        current.ok_or_else(|| AppError::Data("нечего обновлять".into()))
    }

    pub async fn admin_warn_user(&self, id: &str, reason: &str) -> Result<Value, AppError> {
        self.post(
            "/rest/v1/rpc/admin_warn_user",
            json!({ "p_user": id, "p_reason": reason }),
            "return=representation",
        )
        .await
    }

    pub async fn admin_transfer_owner(&self, id: &str, confirm: &str) -> Result<User, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/admin_transfer_owner",
                json!({ "p_user": id, "p_confirm": confirm }),
                "return=representation",
            )
            .await?;

        parse_user_value(value, "не удалось передать владение")
    }

    /// Публичная проверка версии. Вызывается до входа, поэтому без JWT.
    pub async fn version_check(&self, platform: &str) -> Result<VersionCheck, AppError> {
        let value = self
            .public_post(
                "/rest/v1/rpc/check_version",
                json!({
                    "p_platform": platform,
                    "p_current_version": env!("CARGO_PKG_VERSION"),
                }),
            )
            .await?;

        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("ответ проверки версии не разобран: {e}")))
    }

    pub async fn admin_settings(&self) -> Result<Value, AppError> {
        self.get("/rest/v1/rpc/admin_settings").await
    }

    pub async fn admin_set_setting(&self, key: &str, value: Value) -> Result<Value, AppError> {
        self.post(
            "/rest/v1/rpc/admin_set_setting",
            json!({ "p_key": key, "p_value": value }),
            "return=representation",
        )
        .await
    }

    pub async fn admin_ban_user(
        &self,
        id: &str,
        banned: bool,
        reason: Option<&str>,
    ) -> Result<User, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/admin_set_ban",
                json!({ "p_user": id, "p_banned": banned, "p_reason": reason }),
                "return=representation",
            )
            .await?;

        parse_first_user(value, "не удалось изменить бан")
    }

    pub async fn admin_mute_user(
        &self,
        id: &str,
        minutes: i64,
        reason: Option<&str>,
    ) -> Result<User, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/admin_set_mute",
                json!({ "p_user": id, "p_minutes": minutes, "p_reason": reason }),
                "return=representation",
            )
            .await?;

        parse_first_user(value, "не удалось изменить мут")
    }

    pub async fn admin_kill_switch(&self, version: Option<&str>) -> Result<Value, AppError> {
        self.post(
            "/rest/v1/rpc/admin_kill_switch",
            json!({ "p_version": version }),
            "return=representation",
        )
        .await
    }

    pub async fn admin_audit_logs(&self, limit: i64) -> Result<Vec<AuditLog>, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/admin_audit_logs",
                json!({ "p_limit": limit }),
                "return=representation",
            )
            .await?;

        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("журнал аудита не разобран: {e}")))
    }

    pub async fn admin_audit_feed(
        &self,
        limit: i64,
        action: Option<&str>,
        admin: Option<&str>,
        from: Option<&str>,
        to: Option<&str>,
    ) -> Result<Vec<AuditFeedEntry>, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/admin_audit_feed",
                json!({
                    "p_limit": limit,
                    "p_action": action,
                    "p_admin": admin,
                    "p_from": from,
                    "p_to": to,
                }),
                "return=representation",
            )
            .await?;

        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("журнал действий не разобран: {e}")))
    }

    // -----------------------------------------------------------------------
    // Стикеры и паки (UGC)
    // -----------------------------------------------------------------------

    pub async fn sticker_pack_feed(&self, path: &str) -> Result<Vec<StickerPack>, AppError> {
        let value = self.get(path).await?;
        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("паки стикеров не разобраны: {e}")))
    }

    pub async fn official_sticker_packs(&self) -> Result<Vec<StickerPack>, AppError> {
        self.sticker_pack_feed(
            "/rest/v1/sticker_pack_feed?select=*&is_official=eq.true&is_active=eq.true&order=name.asc",
        )
        .await
    }

    pub async fn my_sticker_packs(&self) -> Result<Vec<StickerPack>, AppError> {
        let me = self.require_user_id().await?;
        self.sticker_pack_feed(&format!(
            "/rest/v1/sticker_pack_feed?select=*&or=(author_id.eq.{me},is_subscribed.eq.true)&order=is_official.desc,name.asc"
        ))
        .await
    }

    pub async fn general_sticker_packs(&self, query: &str) -> Result<Vec<StickerPack>, AppError> {
        let term: String = query
            .trim()
            .chars()
            .filter(|ch| !matches!(ch, ',' | '(' | ')' | '*' | '"' | '\\'))
            .take(50)
            .collect();

        let filter = if term.is_empty() {
            "is_approved=eq.true&is_official=eq.false&is_public=eq.true&is_active=eq.true".to_string()
        } else {
            format!(
                "is_approved=eq.true&is_official=eq.false&is_public=eq.true&is_active=eq.true&name=ilike.*{}*",
                urlencoding::encode(&term)
            )
        };

        self.sticker_pack_feed(&format!(
            "/rest/v1/sticker_pack_feed?select=*&{filter}&order=created_at.desc&limit=60"
        ))
        .await
    }

    pub async fn admin_sticker_packs(&self) -> Result<Vec<StickerPack>, AppError> {
        self.sticker_pack_feed(
            "/rest/v1/sticker_pack_feed?select=*&order=created_at.desc&limit=300",
        )
        .await
    }

    pub async fn stickers_for_pack(
        &self,
        pack_id: &str,
        include_all: bool,
    ) -> Result<Vec<Sticker>, AppError> {
        let mut path = format!(
            "/rest/v1/stickers?pack_id=eq.{}&select=*&order=sort_order.asc,created_at.asc",
            urlencoding::encode(pack_id)
        );
        if !include_all {
            path.push_str("&status=eq.approved");
        }

        let value = self.get(&path).await?;
        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("стикеры не разобраны: {e}")))
    }

    pub async fn stickers_by_ids(&self, ids: &[String]) -> Result<Vec<Sticker>, AppError> {
        if ids.is_empty() {
            return Ok(Vec::new());
        }

        let list = ids
            .iter()
            .map(|id| urlencoding::encode(id).to_string())
            .collect::<Vec<_>>()
            .join(",");

        let value = self
            .get(&format!("/rest/v1/stickers?select=*&id=in.({list})"))
            .await?;
        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("стикеры не разобраны: {e}")))
    }

    pub async fn sticker_moderation_queue(&self) -> Result<Vec<Sticker>, AppError> {
        let value = self
            .get("/rest/v1/sticker_moderation_feed?select=*&status=eq.pending&order=created_at.asc&limit=300")
            .await?;
        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("очередь стикеров не разобрана: {e}")))
    }

    pub async fn sticker_notifications(&self) -> Result<Vec<StickerNotification>, AppError> {
        let value = self
            .get("/rest/v1/sticker_notifications?select=*&order=created_at.desc&limit=50")
            .await?;
        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("уведомления стикеров не разобраны: {e}")))
    }

    pub async fn create_sticker_pack(
        &self,
        name: &str,
        cover_url: Option<&str>,
    ) -> Result<StickerPack, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/create_user_sticker_pack",
                json!({ "p_name": name, "p_cover_url": cover_url }),
                "return=representation",
            )
            .await?;

        parse_pack_value(value, "не удалось создать пак")
    }

    pub async fn update_sticker_pack(
        &self,
        id: &str,
        name: Option<&str>,
        cover_url: Option<&str>,
        is_public: Option<bool>,
    ) -> Result<StickerPack, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/update_sticker_pack",
                json!({
                    "p_pack": id,
                    "p_name": name,
                    "p_cover_url": cover_url,
                    "p_public": is_public,
                }),
                "return=representation",
            )
            .await?;

        parse_pack_value(value, "не удалось обновить пак")
    }

    pub async fn delete_sticker_pack(&self, id: &str) -> Result<(), AppError> {
        self.post(
            "/rest/v1/rpc/delete_sticker_pack",
            json!({ "p_pack": id }),
            "return=minimal",
        )
        .await
        .map(|_| ())
    }

    pub async fn add_sticker_to_pack(
        &self,
        pack_id: &str,
        image_url: &str,
        title: Option<&str>,
    ) -> Result<Sticker, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/add_sticker_to_pack",
                json!({
                    "p_pack": pack_id,
                    "p_image_url": image_url,
                    "p_title": title,
                }),
                "return=representation",
            )
            .await?;

        parse_sticker_value(value, "не удалось добавить стикер")
    }

    pub async fn moderate_sticker(
        &self,
        id: &str,
        approve: bool,
        reason: Option<&str>,
    ) -> Result<Sticker, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/moderate_sticker",
                json!({ "p_sticker": id, "p_approve": approve, "p_reason": reason }),
                "return=representation",
            )
            .await?;

        parse_sticker_value(value, "не удалось проверить стикер")
    }

    pub async fn moderate_sticker_pack(
        &self,
        id: &str,
        approve: bool,
        reason: Option<&str>,
    ) -> Result<StickerPack, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/moderate_sticker_pack",
                json!({ "p_pack": id, "p_approve": approve, "p_reason": reason }),
                "return=representation",
            )
            .await?;

        parse_pack_value(value, "не удалось проверить пак")
    }

    pub async fn set_sticker_pack_official(
        &self,
        id: &str,
        official: bool,
    ) -> Result<StickerPack, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/set_sticker_pack_official",
                json!({ "p_pack": id, "p_official": official }),
                "return=representation",
            )
            .await?;

        parse_pack_value(value, "не удалось изменить официальность пака")
    }

    pub async fn set_sticker_pack_active(
        &self,
        id: &str,
        active: bool,
    ) -> Result<StickerPack, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/set_sticker_pack_active",
                json!({ "p_pack": id, "p_active": active }),
                "return=representation",
            )
            .await?;

        parse_pack_value(value, "не удалось скрыть пак")
    }

    pub async fn subscribe_sticker_pack(&self, id: &str) -> Result<(), AppError> {
        self.post(
            "/rest/v1/rpc/subscribe_sticker_pack",
            json!({ "p_pack": id }),
            "return=minimal",
        )
        .await
        .map(|_| ())
    }

    pub async fn unsubscribe_sticker_pack(&self, id: &str) -> Result<(), AppError> {
        self.post(
            "/rest/v1/rpc/unsubscribe_sticker_pack",
            json!({ "p_pack": id }),
            "return=minimal",
        )
        .await
        .map(|_| ())
    }

    pub async fn share_sticker_pack(
        &self,
        pack_id: &str,
        conversation_id: &str,
    ) -> Result<Message, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/share_sticker_pack",
                json!({ "p_pack": pack_id, "p_conversation": conversation_id }),
                "return=representation",
            )
            .await?;

        let mut rows: Vec<Message> = serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("сообщение с паком не разобрано: {e}")))?;
        rows.pop()
            .ok_or_else(|| AppError::Data("сервер не вернул сообщение".into()))
    }

    pub async fn ban_sticker_author(
        &self,
        sticker_id: &str,
        reason: Option<&str>,
    ) -> Result<User, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/admin_ban_sticker_author",
                json!({ "p_sticker": sticker_id, "p_reason": reason }),
                "return=representation",
            )
            .await?;

        parse_user_value(value, "не удалось забанить автора")
    }

    pub async fn mark_sticker_notifications_read(&self) -> Result<(), AppError> {
        self.post(
            "/rest/v1/rpc/mark_sticker_notifications_read",
            json!({}),
            "return=minimal",
        )
        .await
        .map(|_| ())
    }

    pub async fn send_sticker(
        &self,
        conversation_id: &str,
        sticker_id: &str,
    ) -> Result<Message, AppError> {
        let me = self.require_user_id().await?;

        let value = self
            .post(
                "/rest/v1/messages",
                json!({
                    "conversation_id": conversation_id,
                    "sender_id": me,
                    "content": "",
                    "sticker_id": sticker_id,
                }),
                "return=representation",
            )
            .await?;

        let mut messages: Vec<Message> = serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("стикер-сообщение не разобрано: {e}")))?;

        let mut message = messages
            .pop()
            .ok_or_else(|| AppError::Data("сервер не вернул сообщение".into()))?;

        message.sender_name = self
            .profile(&me)
            .await
            .ok()
            .and_then(|p| p.username);

        Ok(message)
    }

    /// Загружает уже сконвертированный WebP в публичный bucket `stickers`.
    pub async fn upload_sticker(&self, bytes: &[u8]) -> Result<String, AppError> {
        if bytes.len() < 12 || &bytes[0..4] != b"RIFF" || &bytes[8..12] != b"WEBP" {
            return Err(AppError::Data("Файл не является WebP".into()));
        }
        if bytes.len() > 512 * 1024 {
            return Err(AppError::Data("Стикер больше 512 КБ".into()));
        }

        let user_id = self.require_user_id().await?;
        let token = self.access_token().await?;
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or(0);
        let path = format!("user_{user_id}/{nanos}.webp");

        let response = self
            .http
            .post(format!("{}/storage/v1/object/stickers/{path}", self.url))
            .header("apikey", &self.anon_key)
            .bearer_auth(token)
            .header("Content-Type", "image/webp")
            .header("x-upsert", "true")
            .body(bytes.to_vec())
            .send()
            .await
            .map_err(|e| AppError::Http(e.to_string()))?;

        let status = response.status();
        let text = response.text().await.unwrap_or_default();
        if !status.is_success() {
            return Err(AppError::Api(format_error(status, &text)));
        }

        Ok(format!(
            "{}/storage/v1/object/public/stickers/{path}",
            self.url
        ))
    }

    /// Загружает голосовую заметку в публичный bucket `voice`.
    /// `mime` проверяется по белому списку, расширение выводится из него.
    pub async fn upload_voice(
        &self,
        bytes: &[u8],
        mime: &str,
    ) -> Result<String, AppError> {
        if bytes.len() > 5 * 1024 * 1024 {
            return Err(AppError::Data("Голосовое больше 5 МБ".into()));
        }
        if bytes.len() < 64 {
            return Err(AppError::Data("Файл голосового пуст".into()));
        }

        let ext = match mime {
            "audio/mp4" | "audio/m4a" | "audio/aac" => "m4a",
            "audio/webm" => "webm",
            "audio/ogg" => "ogg",
            "audio/mpeg" => "mp3",
            other => {
                return Err(AppError::Data(format!(
                    "Неподдерживаемый формат аудио: {other}"
                )))
            }
        };

        let user_id = self.require_user_id().await?;
        let token = self.access_token().await?;
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or(0);
        let path = format!("user_{user_id}/{nanos}.{ext}");

        let response = self
            .http
            .post(format!("{}/storage/v1/object/voice/{path}", self.url))
            .header("apikey", &self.anon_key)
            .bearer_auth(token)
            .header("Content-Type", mime)
            .header("x-upsert", "true")
            .body(bytes.to_vec())
            .send()
            .await
            .map_err(|e| AppError::Http(e.to_string()))?;

        let status = response.status();
        let text = response.text().await.unwrap_or_default();
        if !status.is_success() {
            return Err(AppError::Api(format_error(status, &text)));
        }

        Ok(format!(
            "{}/storage/v1/object/public/voice/{path}",
            self.url
        ))
    }

    pub async fn send_voice(
        &self,
        conversation_id: &str,
        audio_url: &str,
        duration_ms: i64,
        waveform: Option<Value>,
        reply_to: Option<&str>,
    ) -> Result<Message, AppError> {
        let me = self.require_user_id().await?;

        let value = self
            .post(
                "/rest/v1/messages",
                json!({
                    "conversation_id": conversation_id,
                    "sender_id": me,
                    "content": "",
                    "audio_url": audio_url,
                    "audio_duration_ms": duration_ms.clamp(0, 600_000),
                    "waveform": waveform,
                    "reply_to": reply_to,
                }),
                "return=representation",
            )
            .await?;

        let mut messages: Vec<Message> = serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("голосовое сообщение не разобрано: {e}")))?;

        let mut message = messages
            .pop()
            .ok_or_else(|| AppError::Data("сервер не вернул сообщение".into()))?;

        message.sender_name = self
            .profile(&me)
            .await
            .ok()
            .and_then(|p| p.username);

        Ok(message)
    }

    // -----------------------------------------------------------------------
    // Поддержка и кастомные роли
    // -----------------------------------------------------------------------

    pub async fn create_support_ticket(
        &self,
        subject: &str,
        message: &str,
    ) -> Result<SupportTicket, AppError> {
        let user_id = self.require_user_id().await?;
        let value = self
            .post(
                "/rest/v1/support_tickets",
                json!({
                    "user_id": user_id,
                    "subject": subject.trim(),
                    "message": message.trim(),
                    "status": "open"
                }),
                "return=representation",
            )
            .await?;

        serde_json::from_value::<Vec<SupportTicket>>(value)
            .ok()
            .and_then(|mut rows| rows.pop())
            .ok_or_else(|| AppError::Data("тикет не создан".into()))
    }

    pub async fn my_support_tickets(&self) -> Result<Vec<SupportTicket>, AppError> {
        let value = self.post("/rest/v1/rpc/my_support_tickets", json!({}), "return=representation").await?;
        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("тикеты не разобраны: {e}")))
    }

    pub async fn my_support_notifications(&self) -> Result<Vec<SupportNotification>, AppError> {
        let value = self
            .post("/rest/v1/rpc/my_support_notifications", json!({}), "return=representation")
            .await?;
        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("уведомления не разобраны: {e}")))
    }

    pub async fn admin_support_tickets(&self, status: Option<&str>) -> Result<Vec<SupportTicket>, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/admin_support_tickets",
                json!({ "p_status": status }),
                "return=representation",
            )
            .await?;
        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("тикеты не разобраны: {e}")))
    }

    pub async fn admin_support_ticket_update(
        &self,
        ticket_id: &str,
        status: Option<&str>,
        reply: Option<&str>,
    ) -> Result<SupportTicket, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/admin_support_ticket_update",
                json!({
                    "p_ticket_id": ticket_id,
                    "p_status": status,
                    "p_reply": reply
                }),
                "return=representation",
            )
            .await?;

        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("ответ тикета не разобран: {e}")))
    }

    pub async fn admin_custom_roles(&self) -> Result<Vec<CustomRole>, AppError> {
        let value = self
            .post("/rest/v1/rpc/admin_custom_roles", json!({}), "return=representation")
            .await?;
        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("роли не разобраны: {e}")))
    }

    pub async fn admin_create_custom_role(
        &self,
        name: &str,
        weight: i32,
        color: &str,
        permissions: Value,
    ) -> Result<CustomRole, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/admin_create_custom_role",
                json!({
                    "p_name": name.trim(),
                    "p_weight": weight,
                    "p_color": color.trim(),
                    "p_permissions": permissions
                }),
                "return=representation",
            )
            .await?;

        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("роль не создана: {e}")))
    }

    pub async fn admin_assign_custom_role(
        &self,
        user_id: &str,
        role_id: &str,
    ) -> Result<User, AppError> {
        let value = self
            .post(
                "/rest/v1/rpc/admin_assign_custom_role",
                json!({ "p_user_id": user_id, "p_role_id": role_id }),
                "return=representation",
            )
            .await?;

        serde_json::from_value(value)
            .map_err(|e| AppError::Data(format!("роль не назначена: {e}")))
    }

    pub async fn admin_delete_custom_role(&self, role_id: &str) -> Result<(), AppError> {
        self.post(
            "/rest/v1/rpc/admin_delete_custom_role",
            json!({ "p_role_id": role_id }),
            "return=minimal",
        )
        .await?;
        Ok(())
    }

    /// Данные для Realtime-подключения.
    pub async fn realtime_params(&self) -> Result<(String, String), AppError> {
        let token = self.access_token().await?;
        let ws = self
            .url
            .replacen("https://", "wss://", 1)
            .replacen("http://", "ws://", 1);

        Ok((ws, token))
    }

    pub fn anon_key(&self) -> &str {
        &self.anon_key
    }
}

// ---------------------------------------------------------------------------
// Вспомогательные функции
// ---------------------------------------------------------------------------

fn now_secs() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0)
}

fn parse_user_value(value: Value, error: &str) -> Result<User, AppError> {
    match value {
        Value::Array(mut items) if items.len() == 1 => serde_json::from_value(
            items.pop().unwrap_or(Value::Null),
        )
        .map_err(|e| AppError::Data(format!("профиль не разобран: {e}"))),
        Value::Array(_) => Err(AppError::Data(error.to_string())),
        other => serde_json::from_value(other)
            .map_err(|e| AppError::Data(format!("профиль не разобран: {e}"))),
    }
}

fn parse_first_user(value: Value, error: &str) -> Result<User, AppError> {
    parse_user_value(value, error)
}

fn parse_pack_value(value: Value, error: &str) -> Result<StickerPack, AppError> {
    let mut item = match value {
        Value::Array(items) => items.into_iter().next().unwrap_or(Value::Null),
        other => other,
    };

    // RPC возвращает строку таблицы без полей представления.
    if let Value::Object(ref mut map) = item {
        map.entry("sticker_count").or_insert(json!(0));
        map.entry("pending_count").or_insert(json!(0));
        map.entry("is_subscribed").or_insert(json!(false));
        map.entry("author_username").or_insert(Value::Null);
    }

    serde_json::from_value(item).map_err(|e| AppError::Data(format!("{error}: {e}")))
}

fn parse_sticker_value(value: Value, error: &str) -> Result<Sticker, AppError> {
    let mut item = match value {
        Value::Array(items) => items.into_iter().next().unwrap_or(Value::Null),
        other => other,
    };

    if let Value::Object(ref mut map) = item {
        map.entry("sort_order").or_insert(json!(0));
        map.entry("status").or_insert(json!("pending"));
        map.entry("pack_name").or_insert(Value::Null);
        map.entry("author_id").or_insert(Value::Null);
        map.entry("author_username").or_insert(Value::Null);
        map.entry("is_official").or_insert(json!(false));
    }

    serde_json::from_value(item).map_err(|e| AppError::Data(format!("{error}: {e}")))
}

fn parse_response(status: StatusCode, text: &str) -> Result<Value, AppError> {
    if !status.is_success() {
        return Err(AppError::Api(format_error(status, text)));
    }

    if text.trim().is_empty() {
        return Ok(Value::Null);
    }

    serde_json::from_str(text).map_err(|e| AppError::Data(format!("ответ не разобран: {e}")))
}

fn format_error(status: StatusCode, text: &str) -> String {
    let detail = serde_json::from_str::<Value>(text)
        .ok()
        .and_then(|value| {
            value
                .get("message")
                .or_else(|| value.get("error_description"))
                .or_else(|| value.get("error"))
                .and_then(|v| v.as_str())
                .map(|s| s.to_string())
        })
        .unwrap_or_else(|| text.trim().to_string());

    if detail.is_empty() {
        format!("HTTP {status}")
    } else {
        format!("HTTP {status}: {detail}")
    }
}

fn friendly_auth_error(text: &str) -> String {
    let detail = serde_json::from_str::<Value>(text)
        .ok()
        .and_then(|value| {
            value
                .get("msg")
                .or_else(|| value.get("message"))
                .or_else(|| value.get("error_description"))
                .and_then(|v| v.as_str())
                .map(|s| s.to_string())
        })
        .unwrap_or_else(|| text.trim().to_string());

    match detail.as_str() {
        "Invalid login credentials" => "Неверный email или пароль".into(),
        "User already registered" => "Пользователь с таким email уже существует".into(),
        "Email not confirmed" => "Подтвердите email по ссылке из письма".into(),
        "Signups not allowed for this instance" => "Регистрация отключена в проекте".into(),
        _ if detail.is_empty() => "Не удалось выполнить вход".into(),
        _ => detail,
    }
}
