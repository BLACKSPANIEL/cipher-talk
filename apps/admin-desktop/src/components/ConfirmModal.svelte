<script>
  import { onMount, onDestroy } from 'svelte';
  import { confirmState } from '../stores/confirm.js';
  import Icon from './Icon.svelte';

  function cancel() {
    confirmState.finish(false);
  }

  function accept() {
    confirmState.finish(true);
  }

  function onKey(event) {
    if (!$confirmState.open) return;
    if (event.key === 'Escape') cancel();
    if (event.key === 'Enter') accept();
  }

  onMount(() => window.addEventListener('keydown', onKey));
  onDestroy(() => window.removeEventListener('keydown', onKey));
</script>

{#if $confirmState.open}
  <div class="overlay confirm-overlay" role="presentation" on:click|self={cancel}>
    <div class="modal confirm-modal" role="dialog" aria-modal="true" aria-labelledby="confirm-title">
      <div class="confirm-head">
        <span class="confirm-icon" class:danger={$confirmState.danger}>
          <Icon name={$confirmState.danger ? 'alert' : 'shield'} size={22} />
        </span>
        <div>
          <h3 id="confirm-title">{$confirmState.title}</h3>
          {#if $confirmState.message}
            <p>{$confirmState.message}</p>
          {/if}
        </div>
      </div>
      <div class="modal-actions">
        <button class="btn btn-ghost" type="button" on:click={cancel}>{$confirmState.cancelLabel}</button>
        <button
          class="btn {$confirmState.danger ? 'btn-danger' : 'btn-primary'}"
          type="button"
          on:click={accept}
        >
          {$confirmState.confirmLabel}
        </button>
      </div>
    </div>
  </div>
{/if}
