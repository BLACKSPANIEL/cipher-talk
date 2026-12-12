import { writable } from 'svelte/store';

let seq = 0;
export const toasts = writable([]);

export function toast(message, kind = 'info', timeout = 4200) {
  const id = ++seq;
  toasts.update((list) => [...list, { id, message: String(message), kind }]);

  if (timeout > 0) {
    setTimeout(() => dismissToast(id), timeout);
  }
  return id;
}

export function dismissToast(id) {
  toasts.update((list) => list.filter((item) => item.id !== id));
}

export const toastSuccess = (message) => toast(message, 'success');
export const toastError = (message) => toast(message, 'error', 6500);
export const toastInfo = (message) => toast(message, 'info', 4200);
