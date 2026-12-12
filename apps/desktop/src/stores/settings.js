// Локальные настройки интерфейса desktop-клиента.
//
// Это не декоративные переключатели: тема, размер шрифта, превью и компактный
// список действительно применяются к приложению. Приватность и PIN хранятся
// на устройстве, а статус «не в сети» влияет на heartbeat в Supabase.

import { writable } from 'svelte/store';

const KEY = 'cipher_ui_settings';

export const DEFAULTS = {
  theme: 'dark',
  fontScale: 1,
  hidePreviews: false,
  compactChats: false,
  notificationsEnabled: true,
  privacyStatus: 'everyone',
  autoDeleteHours: 0,
  pinEnabled: false,
  pinHash: '',
  glass: true,
  language: 'ru'
};

function read() {
  try {
    const raw = JSON.parse(localStorage.getItem(KEY) ?? '{}');
    return { ...DEFAULTS, ...(raw && typeof raw === 'object' ? raw : {}) };
  } catch {
    return { ...DEFAULTS };
  }
}

function persist(value) {
  try {
    localStorage.setItem(KEY, JSON.stringify(value));
  } catch {
    // localStorage может быть недоступен — настройки просто не сохранятся.
  }
}

export const uiSettings = writable(read());

uiSettings.subscribe(persist);
uiSettings.subscribe(applyAppearance);

export function resolveTheme(theme) {
  if (theme === 'system' && typeof window !== 'undefined') {
    return window.matchMedia?.('(prefers-color-scheme: light)').matches ? 'light' : 'dark';
  }
  return theme === 'light' ? 'light' : 'dark';
}

export function applyAppearance(settings) {
  if (typeof document === 'undefined') return;
  const root = document.documentElement;
  root.dataset.theme = resolveTheme(settings.theme);
  root.dataset.glass = settings.glass === false ? 'off' : 'on';
  root.lang = settings.language === 'en' ? 'en' : 'ru';
  root.style.setProperty('--font-scale', String(settings.fontScale ?? 1));
  root.classList.toggle('compact-chats', Boolean(settings.compactChats));
}

export function setSetting(name, value) {
  uiSettings.update((current) => ({ ...current, [name]: value }));
}

export async function hashPin(pin) {
  const bytes = new TextEncoder().encode(`cipher-talk:${pin}`);
  const digest = await crypto.subtle.digest('SHA-256', bytes);
  return Array.from(new Uint8Array(digest))
    .map((byte) => byte.toString(16).padStart(2, '0'))
    .join('');
}

export async function enablePin(pin) {
  const pinHash = await hashPin(pin);
  uiSettings.update((current) => ({ ...current, pinEnabled: true, pinHash }));
}

export function disablePin() {
  uiSettings.update((current) => ({ ...current, pinEnabled: false, pinHash: '' }));
}

export async function verifyPin(pin) {
  const current = read();
  if (!current.pinHash) return true;
  return (await hashPin(pin)) === current.pinHash;
}

export function resetSettings() {
  uiSettings.set({ ...DEFAULTS });
}
