<script>
  // Настройки и профиль в одном окне: аккаунт, статус, подключение, выход.
  import { createEventDispatcher, onMount } from 'svelte';
  import { session, profile, config, saveProfile, signOut } from '../stores/auth.js';
  import { resetInbox } from '../stores/inbox.js';
  import { resetAnnouncements } from '../stores/announcements.js';
  import Icon from './Icon.svelte';

  const dispatch = createEventDispatcher();
  const VERSION = '1.0.0';

  const STATUSES = [
    { value: 'online', label: 'Онлайн' },
    { value: 'away', label: 'Отошёл' },
    { value: 'offline', label: 'Не в сети' }
  ];

  let username = '';
  let status = 'online';
  let saving = false;
  let error = null;
  let info = null;

  onMount(() => {
    username = $profile?.username ?? '';
    status = $profile?.status ?? 'online';
  });

  $: host = (() => {
    try {
      return new URL($config.url).host;
    } catch {
      return $config.url || 'не настроен';
    }
  })();

  $: initial = (username || $profile?.username || '?').slice(0, 1).toUpperCase();
  $: statusLabel = STATUSES.find((item) => item.value === status)?.label ?? status;

  async function save() {
    saving = true;
    error = null;
    info = null;

    try {
      const updated = await saveProfile(username.trim(), status);
      username = updated.username ?? '';
      status = updated.status ?? 'online';
      info = 'Изменения сохранены';
    } catch (e) {
      error = String(e);
    } finally {
      saving = false;
    }
  }

  async function logout() {
    try {
      await signOut();
      resetInbox();
      resetAnnouncements();
      dispatch('close');
    } catch (e) {
      error = String(e);
    }
  }
</script>

<!-- svelte-ignore a11y-no-static-element-interactions a11y-click-events-have-key-events -->
<div class="modal-backdrop" role="presentation" on:click|self={() => !saving && dispatch('close')}>
  <div class="modal settings-modal">
    <div class="settings-head">
      <h2>Настройки</h2>
      <button class="icon-btn" on:click={() => dispatch('close')} aria-label="Закрыть">
        <Icon name="close" size={17} />
      </button>
    </div>

    <div class="settings-hero">
      <div class="avatar avatar-xl gradient">{initial}</div>
      <div class="settings-hero-body">
        <strong>@{username || 'профиль'}</strong>
        <span>{$session?.email ?? ''}</span>
        <div class="settings-tags">
          <span class="tag tag-accent"><span class="status-dot"></span>{statusLabel}</span>
          <span class="tag">Тариф: {$profile?.tier ?? 'free'}</span>
        </div>
      </div>
    </div>

    <section class="settings-section">
      <h3>Аккаунт</h3>
      <p class="settings-hint">Username виден другим людям — по нему вас находят в Cipher Talk.</p>

      <div class="field">
        <label for="settings-username">Username</label>
        <input id="settings-username" bind:value={username} disabled={saving} />
      </div>

      <div class="field">
        <span class="field-label">Статус</span>
        <div class="segmented">
          {#each STATUSES as option}
            <button
              class="segment"
              class:active={status === option.value}
              on:click={() => (status = option.value)}
              disabled={saving}
            >
              {option.label}
            </button>
          {/each}
        </div>
      </div>

      {#if error}<p class="form-error">{error}</p>{/if}
      {#if info}<p class="form-info">{info}</p>{/if}

      <button class="btn btn-primary" on:click={save} disabled={saving}>
        {saving ? 'Сохраняем…' : 'Сохранить изменения'}
      </button>
    </section>

    <section class="settings-section">
      <h3>Подключение</h3>
      <div class="settings-list">
        <div class="settings-row">
          <span>Сервер</span>
          <strong>{host}</strong>
        </div>
        <div class="settings-row">
          <span>Realtime</span>
          <strong><span class="status-dot"></span>включён</strong>
        </div>
        <div class="settings-row">
          <span>Клиент</span>
          <strong>Windows · {VERSION}</strong>
        </div>
      </div>
    </section>

    <section class="settings-section">
      <h3>Сервис</h3>
      <div class="settings-list">
        <button class="settings-row settings-row-btn" on:click={() => dispatch('updates')}>
          <span>Обновления и тех. работы</span>
          <strong>Открыть <Icon name="chevronDown" size={14} /></strong>
        </button>
        {#if $profile?.is_admin}
          <button class="settings-row settings-row-btn" on:click={() => dispatch('admin')}>
            <span>Администрирование</span>
            <strong>Панель <Icon name="shield" size={14} /></strong>
          </button>
        {/if}
      </div>
    </section>

    <section class="settings-section">
      <h3>О приложении</h3>
      <div class="notice">
        <Icon name="info" size={17} />
        <p>
          MVP: сообщения хранятся на сервере в открытом виде, сквозного шифрования пока нет.
          Группы, файлы и звонки появятся позже.
        </p>
      </div>
    </section>

    <div class="settings-actions">
      <button class="btn btn-danger" on:click={logout} disabled={saving}>
        <Icon name="arrowLeft" size={16} />
        Выйти из аккаунта
      </button>
    </div>
  </div>
</div>
