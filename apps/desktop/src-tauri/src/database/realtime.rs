// Realtime-подписка на новые сообщения.
//
// Supabase Realtime работает по протоколу Phoenix поверх WebSocket.
// Мы подключаемся, вступаем в канал `realtime:public:messages`,
// слушаем INSERT и пересылаем сообщения во фронтенд событием `message:new`.
//
// При обрыве связи задача переподключается с паузой. Отдельного
// «отписаться» нет: при закрытии чата фронтенд просто перестаёт слушать
// событие, а задача живёт до выхода из приложения.

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::time::Duration;

use futures_util::{SinkExt, StreamExt};
use serde_json::{json, Value};
use tauri::{AppHandle, Emitter};
use tokio_tungstenite::tungstenite::Message as WsMessage;
use tokio_tungstenite::connect_async;

use crate::database::models::Message;

const RECONNECT_DELAY: Duration = Duration::from_secs(4);
const HEARTBEAT: Duration = Duration::from_secs(25);

pub async fn subscribe(
    app: AppHandle,
    ws_base: String,
    anon_key: String,
    access_token: String,
    conversation_id: String,
    stop: Arc<AtomicBool>,
) {
    loop {
        if stop.load(Ordering::SeqCst) {
            return;
        }

        match connect(
            &app,
            &ws_base,
            &anon_key,
            &access_token,
            &conversation_id,
            &stop,
        )
        .await
        {
            Ok(()) => {
                // Соединение закрыто штатно — переподключаемся.
            }
            Err(error) => {
                eprintln!("[realtime] {error}");
            }
        }

        tokio::time::sleep(RECONNECT_DELAY).await;
    }
}

async fn connect(
    app: &AppHandle,
    ws_base: &str,
    anon_key: &str,
    access_token: &str,
    conversation_id: &str,
    stop: &AtomicBool,
) -> Result<(), String> {
    let url = format!(
        "{}/realtime/v1/websocket?apikey={}&vsn=1.0.0",
        ws_base,
        urlencoding::encode(anon_key)
    );

    let (mut socket, _) = connect_async(url.as_str())
        .await
        .map_err(|e| format!("не удалось подключиться: {e}"))?;

    let join = json!({
        "topic": "realtime:public:messages",
        "event": "phx_join",
        "payload": {
            "config": {
                "postgres_changes": [
                    { "event": "INSERT", "schema": "public", "table": "messages" }
                ]
            },
            "access_token": access_token
        },
        "ref": "1"
    });

    socket
        .send(WsMessage::Text(join.to_string()))
        .await
        .map_err(|e| format!("не удалось вступить в канал: {e}"))?;

    let mut heartbeat = tokio::time::interval(HEARTBEAT);
    let mut stop_check = tokio::time::interval(Duration::from_secs(1));
    let mut reference: u64 = 1;

    loop {
        tokio::select! {
            _ = stop_check.tick() => {
                if stop.load(Ordering::SeqCst) {
                    let _ = socket.close(None).await;
                    return Ok(());
                }
            }
            _ = heartbeat.tick() => {
                reference += 1;
                let ping = json!({
                    "topic": "phoenix",
                    "event": "heartbeat",
                    "payload": {},
                    "ref": reference.to_string()
                });
                if socket.send(WsMessage::Text(ping.to_string())).await.is_err() {
                    return Ok(());
                }
            }
            frame = socket.next() => {
                match frame {
                    Some(Ok(WsMessage::Text(text))) => {
                        handle_text(app, conversation_id, &text);
                    }
                    Some(Ok(WsMessage::Ping(payload))) => {
                        let _ = socket.send(WsMessage::Pong(payload)).await;
                    }
                    Some(Ok(WsMessage::Close(_))) | None => return Ok(()),
                    Some(Ok(_)) => {}
                    Some(Err(error)) => {
                        return Err(format!("ошибка WebSocket: {error}"));
                    }
                }
            }
        }
    }
}

fn handle_text(app: &AppHandle, conversation_id: &str, text: &str) {
    let value: Value = match serde_json::from_str(text) {
        Ok(value) => value,
        Err(_) => return,
    };

    let event = value.get("event").and_then(Value::as_str).unwrap_or("");

    if event != "postgres_changes" {
        return;
    }

    // Realtime v2 кладёт запись в payload.data.record,
    // старые версии — в payload.record.
    let record = value
        .pointer("/payload/data/record")
        .or_else(|| value.pointer("/payload/record"));

    let Some(record) = record else {
        return;
    };

    let Ok(message) = serde_json::from_value::<Message>(record.clone()) else {
        return;
    };

    // "*" — одна подписка на все чаты пользователя.
    if conversation_id == "*" || message.conversation_id == conversation_id {
        let _ = app.emit("message:new", message);
    }
}
