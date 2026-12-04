/** @type {import('svelte/compiler').CompileOptions} */
export default {
  compilerOptions: {
    // Доступ к window.__TAURI__ не нужен: используем пакет @tauri-apps/api.
    dev: false
  }
};
