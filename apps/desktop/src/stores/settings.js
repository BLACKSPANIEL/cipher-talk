// Локальные настройки интерфейса desktop-клиента.
//
// Это не декоративные переключатели: `hidePreviews` и `compactChats`
// действительно меняют список чатов, а не только выглядят включёнными.

import { writable } from 'svelte/store';

const KEY = 'cipher_ui_settings';

const DEFAULTS = {
  hidePreviews: false,
  compactChats: false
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

export function setSetting(name, value) {
  uiSettings.update((current) => ({ ...current, [name]: value }));
}

export function resetSettings() {
  uiSettings.set({ ...DEFAULTS });
}
