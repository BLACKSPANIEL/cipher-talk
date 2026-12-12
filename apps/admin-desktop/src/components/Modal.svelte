<script>
  import Icon from './Icon.svelte';

  export let title = '';
  export let subtitle = '';
  export let width = '540px';
  export let onClose = () => {};
</script>

<div class="overlay" role="presentation" on:click|self={onClose}>
  <div class="modal" style={`--modal-width: ${width};`} role="dialog" aria-modal="true">
    <header class="modal-head">
      <div>
        <h3>{title}</h3>
        {#if subtitle}<p>{subtitle}</p>{/if}
      </div>
      <button class="icon-btn" type="button" aria-label="Закрыть" on:click={onClose}>
        <Icon name="x" size={16} />
      </button>
    </header>
    <div class="modal-body">
      <slot />
    </div>
    <footer class="modal-actions">
      <slot name="footer" />
    </footer>
  </div>
</div>
