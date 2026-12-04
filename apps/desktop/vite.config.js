import { defineConfig } from 'vite';
import { svelte } from '@sveltejs/vite-plugin-svelte';

// Tauri открывает dev-сервер на 5173, поэтому порт фиксирован.
export default defineConfig({
  plugins: [svelte()],
  clearScreen: false,
  server: {
    port: 5173,
    strictPort: true
  },
  build: {
    target: 'chrome105',
    minify: 'esbuild',
    sourcemap: false
  }
});
