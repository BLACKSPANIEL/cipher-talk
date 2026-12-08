<script>
  // Тонкая плашка «доступно обновление» под шапкой приложения.
  import { updateBanner, dismissUpdate, openUpdate } from '../stores/updates.js';
  import Icon from './Icon.svelte';

  let opening = false;
  let error = null;

  async function download() {
    opening = true;
    error = null;
    try {
      await openUpdate($updateBanner);
    } catch (e) {
      error = String(e);
    } finally {
      opening = false;
    }
  }
</script>

{#if $updateBanner && $updateBanner.status === 'soft'}
  <div class="update-banner" role="status">
    <span class="update-banner-icon"><Icon name="download" size={15} /></span>
    <div class="update-banner-text">
      <strong>Доступно обновление {$updateBanner.latest}</strong>
      <span>
        {$updateBanner.title || 'Новая версия Cipher Talk'}
        {#if $updateBanner.notes} — {$updateBanner.notes}{/if}
      </span>
      {#if error}<span class="update-banner-error">{error}</span>{/if}
    </div>
    <button class="btn btn-primary btn-sm" on:click={download} disabled={opening}>
      {opening ? 'Открываем…' : 'Скачать'}
    </button>
    <button
      class="update-banner-hide"
      on:click={dismissUpdate}
      title="Скрыть на 24 часа"
      aria-label="Скрыть на 24 часа"
    >
      Скрыть на 24 часа
    </button>
  </div>
{/if}
