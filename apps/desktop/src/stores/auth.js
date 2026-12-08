// Состояние авторизации.
//
// Токены не покидают Rust: здесь только id/email сессии и профиль.
// Все ошибки команд Tauri приходят строкой, её и показываем в UI.

import { writable } from 'svelte/store';
import { invoke } from '@tauri-apps/api/core';

export const session = writable(null);
export const profile = writable(null);
export const config = writable({ configured: true, url: '', message: null });

export async function loadConfig() {
  try {
    config.set(await invoke('config_status'));
  } catch (error) {
    config.set({ configured: false, url: '', message: String(error) });
  }
}

export async function restoreSession() {
  const current = await invoke('current_session');
  session.set(current);
  return current;
}

export async function loadProfile() {
  const user = await invoke('get_profile');
  profile.set(user);
  return user;
}

export async function signIn(email, password) {
  const current = await invoke('sign_in', { email, password });
  session.set(current);
  await loadProfile();
  return current;
}

export async function signUp(email, password, username, newsletter = false) {
  const current = await invoke('sign_up', { email, password, username, newsletter });

  if (current) {
    session.set(current);
    await loadProfile();
  }

  return current;
}

export async function signOut() {
  await invoke('sign_out');
  session.set(null);
  profile.set(null);
}

export async function saveProfile(username, status, displayName = null) {
  const user = await invoke('update_profile', {
    username,
    status,
    displayName
  });
  profile.set(user);
  return user;
}

export async function signOutAll() {
  await invoke('sign_out_all');
  session.set(null);
  profile.set(null);
}
