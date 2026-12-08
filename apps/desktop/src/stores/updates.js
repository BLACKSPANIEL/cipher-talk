// Принудительные обновления клиента.
//
// Проверка идёт через публичный RPC check_version(), поэтому работает ещё до
// входа в аккаунт. Ответ сервера:
//   ok       — всё актуально;
//   soft     — показываем баннер, можно скрыть на 24 часа;
//   critical — блокируем интерфейс до скачивания новой версии.
//
// Скрытие soft-баннера хранится локально ровно на сутки. Critical-баннер
// скрыть нельзя: это защита от известных уязвимостей.

import { derived, get, writable } from 'svelte/store';
import { invoke } from '@tauri-apps/api/core';

const DISMISS_KEY = 'cipher_update_dismissed_until';
const HIDE_FOR_MS = 24 * 60 * 60 * 1000;

function readDismissedUntil() {
  const raw = Number(localStorage.getItem(DISMISS_KEY) ?? 0);
  return Number.isFinite(raw) ? raw : 0;
}

export const updateInfo = writable(null);
export const updateError = writable(null);
export const updateChecking = writable(false);
export const updateDismissedUntil = writable(readDismissedUntil());

export const updateBanner = derived(
  [updateInfo, updateDismissedUntil],
  ([$info, $dismissedUntil]) => {
    if (!$info) return null;
    if ($info.status === 'critical') return $info;
    if ($info.status !== 'soft') return null;
    return Date.now() < $dismissedUntil ? null : $info;
  }
);

export function dismissUpdate() {
  const until = Date.now() + HIDE_FOR_MS;
  try {
    localStorage.setItem(DISMISS_KEY, String(until));
  } catch {
    // localStorage может быть недоступен — баннер просто останется видимым.
  }
  updateDismissedUntil.set(until);
}

export async function checkForUpdates({ platform = 'windows', manual = false } = {}) {
  updateChecking.set(true);
  if (manual) updateError.set(null);

  try {
    const info = await invoke('check_version', { platform });
    updateInfo.set(info);
    updateError.set(null);
    return info;
  } catch (e) {
    // Ошибка сети не должна блокировать мессенджер: это не critical-ответ.
    updateError.set(String(e));
    if (manual) throw e;
    return null;
  } finally {
    updateChecking.set(false);
  }
}

export async function openUpdate(info = get(updateInfo)) {
  if (!info?.download_url) return;
  await invoke('open_external', { url: info.download_url });
}
