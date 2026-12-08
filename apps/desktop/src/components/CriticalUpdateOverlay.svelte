<script>
  // Критическое обновление: полностью блокирует интерфейс.
  //
  // У оверлея нет кнопки закрытия, крестика и обработчика Escape.
  // Единственное действие — открыть страницу загрузки в браузере.
  import { onDestroy } from 'svelte';
  import { updateInfo, openUpdate } from '../stores/updates.js';
  import Icon from './Icon.svelte';

  let opening = false;
  let error = null;

  function blockKeys(event) {
    // Не даём закрыть оверлей клавиатурой и не пропускаем сочетания,
    // которые могут сфокусировать скрытый интерфейс под ним.
    if (event.key === 'Escape' || event.key === 'F11') {
      event.preventDefault();
      event.stopPropagation();
    }
  }

  onDestroy(() => {
    document.body.classList.remove('update-locked');
  });

  $: if ($updateInfo?.status === 'critical') {
    document.body.classList.add('update-locked');
  }

  async function download() {
    opening = true;
    error = null;
    try {
      await openUpdate($updateInfo);
    } catch (e) {
      error = String(e);
    } finally {
      opening = false;
    }
  }
</script>

<svelte:window on:keydown|capture={blockKeys} />

{#if $updateInfo?.status === 'critical'}
  <div
    class="critical-update"
    role="alertdialog"
    aria-modal="true"
    aria-labelledby="critical-update-title"
  >
    <div class="critical-update-card">
      <div class="critical-update-icon"><Icon name="shield" size={30} /></div>
      <p class="eyebrow">Обязательное обновление</p>
      <h1 id="critical-update-title">Критическое обновление безопасности</h1>
      <p class="critical-update-text">
        Ваша версия устарела и содержит уязвимости. Обновитесь, чтобы продолжить общение.
      </p>

      <div class="critical-update-versions">
        <span>Сейчас: <strong>{$updateInfo.current_version}</strong></span>
        <span>Требуется: <strong>{$updateInfo.min_version || $updateInfo.latest}</strong></span>
      </div>

      {#if $updateInfo.notes}
        <p class="critical-update-notes">{$updateInfo.notes}</p>
      {/if}

      {#if error}<p class="form-error">{error}</p>{/if}

      <button class="btn btn-primary btn-lg btn-block" on:click={download} disabled={opening}>
        <Icon name="download" size={18} />
        {opening ? 'Открываем браузер…' : 'Обновить сейчас'}
      </button>

      <p class="critical-update-foot">
        После установки новой версии запустите Cipher Talk заново.
      </p>
    </div>
  </div>
{/if}
