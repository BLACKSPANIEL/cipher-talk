<script>
  // Настройки: реальные действия, а не декоративные строки.
  //
  // Профиль сохраняется на сервере, подписка на рассылку меняется через RPC,
  // соединение проверяется живым запросом, а внешний вид действительно
  // влияет на список чатов.
  import { createEventDispatcher, onMount } from 'svelte';
  import { invoke } from '@tauri-apps/api/core';
  import { session, profile, config, saveProfile, signOut } from '../stores/auth.js';
  import { resetInbox } from '../stores/inbox.js';
  import { resetAnnouncements } from '../stores/announcements.js';
  import { uiSettings, setSetting, resetSettings } from '../stores/settings.js';
  import { humanError } from '../lib/errors.js';
  import Icon from './Icon.svelte';

  const dispatch = createEventDispatcher();

  const STATUSES = [
    { value: 'online', label: 'Онлайн' },
    { value: 'away', label: 'Отошёл' },
    { value: 'offline', label: 'Не в сети' }
  ];

  // Внутренние значения остаются free/plus/elite. Названия нейтральные,
  // без маркетингового деления на «элиту».
  const TIER_LABEL = {
    free: 'Базовый',
    plus: 'Расширенный',
    elite: 'Полный'
  };

  const TABS = [
    { id: 'profile', label: 'Профиль' },
    { id: 'appearance', label: 'Вид' },
    { id: 'connection', label: 'Связь' },
    { id: 'about', label: 'О программе' }
  ];

  let tab = 'profile';
  let username = '';
  let status = 'online';
  let saving = false;
  let error = null;
  let info = null;

  let appInfo = null;
  let connection = null;
  let checking = false;

  let newsletter = false;
  let newsletterBusy = false;

  onMount(async () => {
    username = $profile?.username ?? '';
    status = $profile?.status ?? 'online';

    try {
      appInfo = await invoke('app_info');
    } catch {
      appInfo = null;
    }

    try {
      newsletter = await invoke('newsletter_status');
    } catch {
      newsletter = false;
    }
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
  $: tierLabel = TIER_LABEL[$profile?.tier] ?? $profile?.tier ?? '—';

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
      error = humanError(e);
    } finally {
      saving = false;
    }
  }

  async function checkConnection() {
    checking = true;
    connection = null;
    error = null;

    try {
      connection = await invoke('check_connection');
    } catch (e) {
      connection = { ok: false, latency_ms: 0, message: humanError(e) };
    } finally {
      checking = false;
    }
  }

  async function toggleNewsletter() {
    newsletterBusy = true;
    error = null;
    info = null;

    try {
      newsletter = await invoke('set_newsletter', { subscribed: !newsletter });
      info = newsletter ? 'Подписка включена' : 'Подписка выключена';
    } catch (e) {
      error = humanError(e);
    } finally {
      newsletterBusy = false;
    }
  }

  async function openUrl(url) {
    if (!url) return;
    try {
      await invoke('open_external', { url });
    } catch (e) {
      error = humanError(e);
    }
  }

  async function logout() {
    try {
      await signOut();
      resetInbox();
      resetAnnouncements();
      dispatch('close');
    } catch (e) {
      error = humanError(e);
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
          <span class="tag">Уровень: {tierLabel}</span>
        </div>
      </div>
    </div>

    <div class="settings-tabs" role="tablist">
      {#each TABS as item}
        <button
          class="settings-tab"
          class:active={tab === item.id}
          role="tab"
          aria-selected={tab === item.id}
          on:click={() => {
            tab = item.id;
            error = null;
            info = null;
          }}
        >
          {item.label}
        </button>
      {/each}
    </div>

    {#if tab === 'profile'}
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
        <h3>Рассылка</h3>
        <label class="switch-row">
          <span>
            <strong>Новости проекта</strong>
            <small>Обновления и важные объявления на {$session?.email ?? 'email'}</small>
          </span>
          <input
            type="checkbox"
            checked={newsletter}
            disabled={newsletterBusy}
            on:change={toggleNewsletter}
          />
        </label>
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
    {:else if tab === 'appearance'}
      <section class="settings-section">
        <h3>Внешний вид</h3>
        <p class="settings-hint">Изменения применяются к списку чатов сразу и сохраняются на этом устройстве.</p>

        <label class="switch-row">
          <span>
            <strong>Скрывать превью</strong>
            <small>Не показывать текст последнего сообщения в списке</small>
          </span>
          <input
            type="checkbox"
            checked={$uiSettings.hidePreviews}
            on:change={(event) => setSetting('hidePreviews', event.currentTarget.checked)}
          />
        </label>

        <label class="switch-row">
          <span>
            <strong>Компактный список</strong>
            <small>Меньше отступов — больше чатов на экране</small>
          </span>
          <input
            type="checkbox"
            checked={$uiSettings.compactChats}
            on:change={(event) => setSetting('compactChats', event.currentTarget.checked)}
          />
        </label>

        <button class="btn btn-ghost btn-block" on:click={resetSettings}>
          Сбросить настройки интерфейса
        </button>
      </section>
    {:else if tab === 'connection'}
      <section class="settings-section">
        <h3>Подключение</h3>
        <p class="settings-hint">Проверка делает настоящий запрос к Supabase и показывает задержку.</p>

        <div class="settings-list">
          <div class="settings-row">
            <span>Сервер</span>
            <strong>{host}</strong>
          </div>
          <div class="settings-row">
            <span>Supabase</span>
            <strong>{appInfo?.supabase_url ?? '—'}</strong>
          </div>
          <div class="settings-row">
            <span>Realtime</span>
            <strong><span class="status-dot"></span>подписка активна</strong>
          </div>
          <div class="settings-row">
            <span>Клиент</span>
            <strong>Windows · {appInfo?.version ?? '—'}</strong>
          </div>
        </div>

        <button class="btn btn-primary btn-block" on:click={checkConnection} disabled={checking}>
          {checking ? 'Проверяем…' : 'Проверить соединение'}
        </button>

        {#if connection}
          <div class="diag" class:ok={connection.ok} class:bad={!connection.ok}>
            <strong>{connection.ok ? 'Соединение работает' : 'Сервер недоступен'}</strong>
            <span>
              {connection.ok
                ? `Ответ за ${connection.latency_ms} мс`
                : connection.message ?? 'Проверьте интернет и повторите.'}
            </span>
          </div>
        {/if}
      </section>
    {:else if tab === 'about'}
      <section class="settings-section">
        <h3>О приложении</h3>
        <div class="settings-list">
          <div class="settings-row">
            <span>Версия</span>
            <strong>{appInfo?.version ?? '—'}</strong>
          </div>
          <div class="settings-row">
            <span>Платформа</span>
            <strong>{appInfo?.platform ?? 'windows'}</strong>
          </div>
          <div class="settings-row">
            <span>Сайт</span>
            <strong>cipher-talk-site.vercel.app</strong>
          </div>
        </div>

        <button class="btn btn-primary btn-block" on:click={() => openUrl(appInfo?.download_url)}>
          <Icon name="download" size={16} />
          Проверить обновления
        </button>
        <button class="btn btn-ghost btn-block" on:click={() => openUrl(appInfo?.site_url)}>
          Открыть сайт проекта
        </button>
      </section>

      <section class="settings-section">
        <div class="notice">
          <Icon name="info" size={17} />
          <p>
            MVP: сообщения хранятся на сервере в открытом виде, сквозного шифрования пока нет.
            Группы, файлы и звонки появятся позже.
          </p>
        </div>
      </section>
    {/if}

    <div class="settings-actions">
      <button class="btn btn-danger" on:click={logout} disabled={saving}>
        <Icon name="arrowLeft" size={16} />
        Выйти из аккаунта
      </button>
    </div>
  </div>
</div>
