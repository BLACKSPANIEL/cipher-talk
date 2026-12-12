<script>
  import { confirmState } from '../stores/confirm.js';
  import Icon from './Icon.svelte';

  function close(value) {
    confirmState.finish(value);
  }

  function onKeydown(event) {
    if (!$confirmState.open) return;
    if (event.key === 'Escape') close(false);
    if (event.key === 'Enter') close(true);
  }
</script>

<svelte:window on:keydown={onKeydown} />

{#if $confirmState.open}
  <!-- svelte-ignore a11y-no-static-element-interactions a11y-click-events-have-key-events -->
  <div class="modal-backdrop confirm-backdrop" role="presentation" on:click|self={() => close(false)}>
    <div class="modal confirm-modal" role="alertdialog" aria-modal="true">
      <div class="confirm-head">
        <span class="confirm-icon" class:danger={$confirmState.danger}>
          <Icon name={$confirmState.danger ? 'alert' : 'info'} size={20} />
        </span>
        <h2>{$confirmState.title}</h2>
      </div>

      {#if $confirmState.message}
        <p>{$confirmState.message}</p>
      {/if}

      <div class="modal-actions">
        <button class="btn btn-ghost" on:click={() => close(false)}>
          {$confirmState.cancelLabel}
        </button>
        <button
          class="btn"
          class:btn-danger={$confirmState.danger}
          class:btn-primary={!$confirmState.danger}
          on:click={() => close(true)}
        >
          {$confirmState.confirmLabel}
        </button>
      </div>
    </div>
  </div>
{/if}

<style>
  .confirm-backdrop {
    z-index: 150;
  }

  .confirm-modal {
    max-width: 380px;
  }

  .confirm-head {
    display: flex;
    align-items: center;
    gap: 10px;
    margin-bottom: 6px;
  }

  .confirm-head h2 {
    margin: 0;
  }

  .confirm-icon {
    display: grid;
    place-items: center;
    width: 38px;
    height: 38px;
    border-radius: 12px;
    flex: none;
    background: rgba(34, 197, 94, 0.14);
    color: var(--accent);
  }

  .confirm-icon.danger {
    background: rgba(239, 68, 68, 0.14);
    color: var(--danger);
  }
</style>
