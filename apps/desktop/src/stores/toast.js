// Всплывающие уведомления вместо alert().
//
// Каждый toast живёт 4 секунды и складывается в очередь. Компонент Toasts
// рисует их поверх приложения и не блокирует интерфейс.
import { writable } from 'svelte/store';

let seq = 0;
export const toasts = writable([]);

export function toast(message, kind = 'info', timeout = 4000) {
  const id = ++seq;
  toasts.update((list) => [...list, { id, message: String(message), kind }]);

  if (timeout > 0) {
    setTimeout(() => dismiss(id), timeout);
  }
  return id;
}

export function dismiss(id) {
  toasts.update((list) => list.filter((item) => item.id !== id));
}

export const toastError = (message) => toast(message, 'error', 6000);
export const toastSuccess = (message) => toast(message, 'success');
