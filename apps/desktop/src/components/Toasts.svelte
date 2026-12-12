<script>
  import { fly } from 'svelte/transition';
  import { toasts, dismiss } from '../stores/toast.js';
  import Icon from './Icon.svelte';

  const ICONS = { success: 'check', error: 'alert', info: 'info' };
</script>

<div class="toast-stack" aria-live="polite">
  {#each $toasts as item (item.id)}
    <div class="toast toast-{item.kind}" transition:fly={{ y: 14, duration: 160 }}>
      <span class="toast-icon"><Icon name={ICONS[item.kind] ?? 'info'} size={16} /></span>
      <span class="toast-text">{item.message}</span>
      <button class="toast-close" on:click={() => dismiss(item.id)} aria-label="Закрыть">
        <Icon name="close" size={13} />
      </button>
    </div>
  {/each}
</div>

<style>
  .toast-stack {
    position: fixed;
    right: 20px;
    bottom: 20px;
    z-index: 200;
    display: flex;
    flex-direction: column;
    gap: 8px;
    max-width: min(380px, calc(100vw - 40px));
    pointer-events: none;
  }

  .toast {
    pointer-events: auto;
    display: flex;
    align-items: flex-start;
    gap: 9px;
    padding: 11px 12px;
    border-radius: 13px;
    background: rgba(17, 26, 34, 0.96);
    border: 1px solid rgba(255, 255, 255, 0.12);
    box-shadow: 0 18px 46px rgba(0, 0, 0, 0.45);
    backdrop-filter: blur(18px);
    color: var(--text);
    font-size: 12.5px;
    line-height: 1.4;
  }

  .toast-icon {
    flex: none;
    margin-top: 1px;
    color: var(--accent);
  }

  .toast-error {
    border-color: rgba(239, 68, 68, 0.45);
  }

  .toast-error .toast-icon {
    color: var(--danger);
  }

  .toast-text {
    flex: 1;
    overflow-wrap: anywhere;
  }

  .toast-close {
    flex: none;
    color: var(--muted);
    padding: 2px;
  }

  .toast-close:hover {
    color: var(--text);
  }
</style>
