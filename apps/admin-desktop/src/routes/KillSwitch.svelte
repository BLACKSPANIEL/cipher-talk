<script>
  import { onMount } from 'svelte';
  import Icon from '../components/Icon.svelte';
  import { humanError } from '../lib/errors.js';
  import { rpc, select } from '../lib/supabase.js';
  import { askConfirm } from '../stores/confirm.js';
  import { capabilities } from '../stores/session.js';
  import { toastError, toastSuccess } from '../stores/toast.js';

  const DOWNLOAD_URL = 'https://cipher-talk-sigma.vercel.app/download/';

  let settings = {};
  let loading = true;
  let minVersion = '';
  let downloadUrl = '';
  let saving = false;
  let killing = false;
  let error = '';

  onMount(load);

  async function load() {
    loading = true;
    error = '';
    try {
      const value = await rpc('admin_settings');
      settings = value || {};
    } catch {
      try {
        const rows = await select('system_settings', 'select=key,value');
        settings = Object.fromEntries((rows || []).map((row) => [row.key, row.value]));
      } catch (loadError) {
        settings = {};
        toastError(humanError(loadError, 'Не удалось загрузить настройки'));
      }
    }

    const updates = settings.updates || {};
    minVersion = updates.min_version || '0.0.0';
    downloadUrl = updates.download_url || '';
    loading = false;
  }

  async function save() {
    error = '';
    const cleanMin = minVersion.trim();

    if (!/^\d+(\.\d+){0,3}$/.test(cleanMin)) {
      error = 'Укажите версию в формате 1.4.0.';
      return;
    }
    if (downloadUrl.trim() && !/^https?:\/\//i.test(downloadUrl.trim())) {
      error = 'Ссылка на загрузку должна начинаться с http:// или https://.';
      return;
    }

    saving = true;
    try {
      const payload = {
        ...(settings.updates || {}),
        min_version: cleanMin,
        download_url: downloadUrl.trim()
      };
      await rpc('admin_set_setting', { p_key: 'updates', p_value: payload });
      settings = { ...settings, updates: payload };
      toastSuccess('Настройки версии сохранены');
    } catch (saveError) {
      error = humanError(saveError, 'Не удалось сохранить настройки версии');
      toastError(error);
    } finally {
      saving = false;
    }
  }

  async function killSwitch() {
    const ok = await askConfirm({
      title: 'Заблокировать версии ниже 1.4.0?',
      message:
        'Клиенты с версией ниже 1.4.0 получат обязательное обновление. Min version станет 1.4.0, ссылка загрузки будет обновлена. Действие попадёт в аудит.',
      confirmLabel: 'Заблокировать версии',
      danger: true
    });
    if (!ok) return;

    killing = true;
    try {
      await rpc('admin_set_setting', {
        p_key: 'updates',
        p_value: {
          min_version: '1.4.0',
          download_url: DOWNLOAD_URL
        }
      });
      minVersion = '1.4.0';
      downloadUrl = DOWNLOAD_URL;
      settings = {
        ...settings,
        updates: {
          min_version: '1.4.0',
          download_url: DOWNLOAD_URL
        }
      };
      toastSuccess('Kill switch сработал: минимум 1.4.0');
    } catch (killError) {
      toastError(humanError(killError, 'Не удалось применить kill switch'));
    } finally {
      killing = false;
    }
  }
</script>

{#if loading}
  <div class="empty-state">
    <span class="spinner"></span>
    <p>Загружаем настройки версии…</p>
  </div>
{:else}
  <div class="settings-grid">
    <section class="glass panel">
      <div class="panel-head">
        <div>
          <h2>Разрешённая версия</h2>
          <p>Минимальная версия клиента из `updates`.</p>
        </div>
        <span class="pill">{settings.updates?.min_version || minVersion || '—'}</span>
      </div>

      <label class="field">
        <span>Минимальная версия</span>
        <input bind:value={minVersion} placeholder="1.4.0" disabled={saving || !$capabilities?.can_settings} />
      </label>

      <label class="field">
        <span>Ссылка на загрузку</span>
        <input bind:value={downloadUrl} placeholder="https://…/download/" disabled={saving || !$capabilities?.can_settings} />
      </label>

      {#if error}
        <div class="form-error">
          <Icon name="alert" size={16} />
          <span>{error}</span>
        </div>
      {/if}

      <div class="panel-actions">
        <button
          class="btn btn-primary"
          type="button"
          on:click={save}
          disabled={saving || !$capabilities?.can_settings}
        >
          {saving ? 'Сохраняем…' : 'Сохранить версию'}
        </button>
        {#if !$capabilities?.can_settings}
          <span class="muted small-note">Нужен доступ owner/super_admin.</span>
        {/if}
      </div>
    </section>

    <section class="glass panel danger-panel">
      <div class="panel-head">
        <div>
          <h2>Kill switch</h2>
          <p>Принудительное обновление старых клиентов.</p>
        </div>
        <span class="pill pill-danger">опасно</span>
      </div>

      <p class="settings-copy">
        Кнопка выставит <code>min_version = 1.4.0</code> и ссылку
        <code>{DOWNLOAD_URL}</code>. Клиенты ниже 1.4.0 получат блокирующий
        экран с кнопкой обновления.
      </p>

      <div class="callout">
        <Icon name="shield" size={17} />
        <span>Доступно только owner и super_admin (`can_kill_switch`).</span>
      </div>

      <button
        class="btn btn-danger btn-block"
        type="button"
        on:click={killSwitch}
        disabled={killing || !$capabilities?.can_kill_switch}
      >
        {killing ? 'Применяем…' : 'Заблокировать версии ниже 1.4.0'}
      </button>
    </section>
  </div>
{/if}
