// Локальное состояние списка чатов: непрочитанные и закреплённые.
//
// Сервер пока не хранит last_read, поэтому счётчики живут на устройстве.
// Это честный MVP-компромисс: данные не покидают машину и сбрасываются
// при выходе из аккаунта.

import { writable } from 'svelte/store';

const KEY = 'cipher.inbox.v1';

function load() {
  try {
    const raw = localStorage.getItem(KEY);
    if (!raw) return { unread: {}, pinned: {}, muted: {} };
    const parsed = JSON.parse(raw);
    return {
      unread: parsed?.unread ?? {},
      pinned: parsed?.pinned ?? {},
      muted: parsed?.muted ?? {}
    };
  } catch {
    return { unread: {}, pinned: {}, muted: {} };
  }
}

export const inbox = writable(load());

inbox.subscribe((value) => {
  try {
    localStorage.setItem(KEY, JSON.stringify(value));
  } catch {
    // Приватный режим или переполненное хранилище — не критично.
  }
});

export function bumpUnread(conversationId) {
  if (!conversationId) return;
  inbox.update((state) => ({
    ...state,
    unread: {
      ...state.unread,
      [conversationId]: Math.min(99, (state.unread[conversationId] ?? 0) + 1)
    }
  }));
}

export function markRead(conversationId) {
  if (!conversationId) return;
  inbox.update((state) => {
    if (!state.unread[conversationId]) return state;
    const unread = { ...state.unread };
    delete unread[conversationId];
    return { ...state, unread };
  });
}

export function togglePin(conversationId) {
  if (!conversationId) return;
  inbox.update((state) => {
    const pinned = { ...state.pinned };
    if (pinned[conversationId]) delete pinned[conversationId];
    else pinned[conversationId] = true;
    return { ...state, pinned };
  });
}

export function toggleMute(conversationId) {
  if (!conversationId) return;
  inbox.update((state) => {
    const muted = { ...(state.muted ?? {}) };
    if (muted[conversationId]) delete muted[conversationId];
    else muted[conversationId] = true;
    return { ...state, muted };
  });
}

export function resetInbox() {
  inbox.set({ unread: {}, pinned: {}, muted: {} });
}
