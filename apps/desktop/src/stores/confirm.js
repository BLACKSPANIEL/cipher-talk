// Модальное подтверждение опасных действий вместо confirm().
//
// Использование:
//   if (await askConfirm({ title, message, confirmLabel: 'Удалить', danger: true })) ...
import { writable } from 'svelte/store';

const initial = {
  open: false,
  title: 'Подтвердите действие',
  message: '',
  confirmLabel: 'Подтвердить',
  cancelLabel: 'Отмена',
  danger: false,
  resolve: null
};

function createStore() {
  const { subscribe, set, update } = writable(initial);

  return {
    subscribe,
    ask(options = {}) {
      return new Promise((resolve) => {
        set({
          open: true,
          title: options.title ?? 'Подтвердите действие',
          message: options.message ?? '',
          confirmLabel: options.confirmLabel ?? 'Подтвердить',
          cancelLabel: options.cancelLabel ?? 'Отмена',
          danger: Boolean(options.danger),
          resolve
        });
      });
    },
    finish(value) {
      let resolver = null;
      update((state) => {
        resolver = state.resolve;
        return { ...state, open: false, resolve: null };
      });
      if (resolver) resolver(value);
    }
  };
}

export const confirmState = createStore();

export function askConfirm(options) {
  return confirmState.ask(options);
}
