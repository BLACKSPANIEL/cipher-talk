<script>
  import { toasts, dismissToast } from '../stores/toast.js';
  import Icon from './Icon.svelte';
</script>

<div class="toast-stack" aria-live="polite">
  {#each $toasts as item (item.id)}
    <div class="toast toast-{item.kind}">
      <span class="toast-icon">
        <Icon name={item.kind === 'success' ? 'check' : item.kind === 'error' ? 'alert' : 'shield'} size={17} />
      </span>
      <span class="toast-text">{item.message}</span>
      <button class="toast-close" type="button" aria-label="Закрыть" on:click={() => dismissToast(item.id)}>
        <Icon name="x" size={14} />
      </button>
    </div>
  {/each}
</div>
