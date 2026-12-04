<script>
  // Своя шапка окна: в Tauri отключены системные decorations.
  import { onMount } from 'svelte';
  import { getCurrentWindow } from '@tauri-apps/api/window';
  import Icon from './Icon.svelte';

  let win = null;
  let maximized = false;
  let available = false;

  onMount(() => {
    available = typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window;
    if (!available) return;

    win = getCurrentWindow();
    let unlisten = null;

    win.isMaximized().then((value) => (maximized = value)).catch(() => {});
    win
      .onResized(async () => {
        try {
          maximized = await win.isMaximized();
        } catch {
          // окно могло закрыться
        }
      })
      .then((fn) => (unlisten = fn))
      .catch(() => {});

    return () => {
      if (unlisten) unlisten();
    };
  });

  async function minimize() {
    try {
      await win?.minimize();
    } catch {
      // ignore
    }
  }

  async function toggleMaximize() {
    try {
      await win?.toggleMaximize();
      maximized = await win.isMaximized();
    } catch {
      // ignore
    }
  }

  async function close() {
    try {
      await win?.close();
    } catch {
      // ignore
    }
  }
</script>

<header class="titlebar">
  <div class="titlebar-brand" data-tauri-drag-region>
    <span class="titlebar-mark">C</span>
    <span>Cipher Talk</span>
  </div>

  <div class="titlebar-drag" data-tauri-drag-region></div>

  {#if available}
    <div class="titlebar-actions">
      <button class="tb-btn" on:click={minimize} aria-label="Свернуть" title="Свернуть">
        <Icon name="minimize" size={15} />
      </button>
      <button
        class="tb-btn"
        on:click={toggleMaximize}
        aria-label={maximized ? 'Восстановить' : 'Развернуть'}
        title={maximized ? 'Восстановить' : 'Развернуть'}
      >
        <Icon name={maximized ? 'restore' : 'maximize'} size={14} />
      </button>
      <button class="tb-btn close" on:click={close} aria-label="Закрыть" title="Закрыть">
        <Icon name="close" size={15} />
      </button>
    </div>
  {/if}
</header>
