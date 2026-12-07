// Сервисные объявления: тех.работы, обновления, инциденты.
//
// Данные приходят из таблицы announcements. RLS отдаёт обычному пользователю
// только активные объявления в окне показа, администратору — все.
// Скрытые пользователем баннеры хранятся локально.

import { derived, get, writable } from 'svelte/store';
import { invoke } from '@tauri-apps/api/core';

const DISMISS_KEY = 'cipher_announcements_dismissed';

export const announcements = writable([]);
export const error = writable(null);

function readDismissed() {
  try {
    const raw = JSON.parse(localStorage.getItem(DISMISS_KEY) ?? '[]');
    return new Set(Array.isArray(raw) ? raw : []);
  } catch {
    return new Set();
  }
}

export const dismissed = writable(readDismissed());

const KIND_RANK = { incident: 0, maintenance: 1, update: 2, info: 3 };

export function isLive(item, now = Date.now()) {
  if (!item?.is_active) return false;
  const start = item.starts_at ? Date.parse(item.starts_at) : 0;
  const end = item.ends_at ? Date.parse(item.ends_at) : Infinity;
  return now >= start && now < end;
}

export const liveAnnouncements = derived(announcements, ($all) =>
  $all
    .filter((item) => isLive(item))
    .sort((a, b) => (KIND_RANK[a.kind] ?? 9) - (KIND_RANK[b.kind] ?? 9))
);

export const bannerAnnouncement = derived(
  [liveAnnouncements, dismissed],
  ([$live, $dismissed]) => $live.find((item) => !$dismissed.has(item.id)) ?? null
);

export async function loadAnnouncements() {
  try {
    // Публичная команда работает и до входа: RLS отдаёт только активные
    // объявления в окне показа.
    const rows = await invoke('public_announcements');
    announcements.set(rows ?? []);
    error.set(null);
    return rows ?? [];
  } catch (e) {
    error.set(String(e));
    return [];
  }
}

export function dismissAnnouncement(id) {
  dismissed.update((current) => {
    const next = new Set(current);
    next.add(id);
    try {
      localStorage.setItem(DISMISS_KEY, JSON.stringify([...next]));
    } catch {
      // localStorage может быть недоступен — не критично.
    }
    return next;
  });
}

export function resetAnnouncements() {
  announcements.set([]);
  dismissed.set(new Set());
  try {
    localStorage.removeItem(DISMISS_KEY);
  } catch {
    // ignore
  }
}

export function refreshAnnouncements() {
  return loadAnnouncements();
}

export function getAnnouncements() {
  return get(announcements);
}
