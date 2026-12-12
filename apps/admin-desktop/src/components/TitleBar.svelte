<script>
  function inTauri() {
    return typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window;
  }

  async function currentWindow() {
    const mod = await import('@tauri-apps/api/window');
    return mod.getCurrentWindow();
  }

  async function minimize() {
    if (!inTauri()) return;
    try {
      (await currentWindow()).minimize();
    } catch {
      // ignore
    }
  }

  async function toggleMaximize() {
    if (!inTauri()) return;
    try {
      (await currentWindow()).toggleMaximize();
    } catch {
      // ignore
    }
  }

  async function close() {
    if (!inTauri()) return;
    try {
      (await currentWindow()).close();
    } catch {
      // ignore
    }
  }
</script>

<header class="titlebar">
  <div class="titlebar-brand" data-tauri-drag-region>
    <span class="titlebar-mark">C</span>
    <span>Cipher Talk Admin</span>
  </div>
  <div class="titlebar-drag" data-tauri-drag-region></div>
  <div class="titlebar-actions">
    <button class="tb-btn" type="button" title="Свернуть" aria-label="Свернуть" on:click={minimize}>
      <svg width="12" height="12" viewBox="0 0 12 12" aria-hidden="true">
        <path d="M2 6h8" stroke="currentColor" stroke-width="1.2" />
      </svg>
    </button>
    <button class="tb-btn" type="button" title="Развернуть" aria-label="Развернуть" on:click={toggleMaximize}>
      <svg width="12" height="12" viewBox="0 0 12 12" aria-hidden="true">
        <rect x="2.4" y="2.4" width="7.2" height="7.2" fill="none" stroke="currentColor" stroke-width="1.2" />
      </svg>
    </button>
    <button class="tb-btn close" type="button" title="Закрыть" aria-label="Закрыть" on:click={close}>
      <svg width="12" height="12" viewBox="0 0 12 12" aria-hidden="true">
        <path d="M2.6 2.6l6.8 6.8M9.4 2.6L2.6 9.4" stroke="currentColor" stroke-width="1.2" />
      </svg>
    </button>
  </div>
</header>
