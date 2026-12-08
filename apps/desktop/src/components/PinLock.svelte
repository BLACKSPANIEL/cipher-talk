<script>
  // Блокировка приложения локальным PIN-кодом.
  import { createEventDispatcher } from 'svelte';
  import { verifyPin } from '../stores/settings.js';
  import Icon from './Icon.svelte';

  const dispatch = createEventDispatcher();

  let pin = '';
  let error = null;
  let busy = false;

  async function submit() {
    if (busy || pin.length < 4) return;
    busy = true;
    error = null;
    if (await verifyPin(pin)) {
      pin = '';
      dispatch('unlock');
    } else {
      error = 'Неверный PIN';
      pin = '';
    }
    busy = false;
  }
</script>

<div class="pin-lock" role="dialog" aria-modal="true" aria-labelledby="pin-title">
  <div class="pin-card">
    <div class="pin-icon"><Icon name="lock" size={26} /></div>
    <h1 id="pin-title">Cipher Talk заблокирован</h1>
    <p>Введите PIN-код, чтобы вернуться к переписке.</p>

    <!-- svelte-ignore a11y-autofocus -->
    <input
      class="pin-input"
      type="password"
      inputmode="numeric"
      maxlength="6"
      bind:value={pin}
      on:keydown={(event) => event.key === 'Enter' && submit()}
      placeholder="••••"
      autofocus
    />

    {#if error}<p class="form-error">{error}</p>{/if}

    <button class="btn btn-primary btn-block" on:click={submit} disabled={busy || pin.length < 4}>
      {busy ? 'Проверяем…' : 'Разблокировать'}
    </button>
  </div>
</div>
