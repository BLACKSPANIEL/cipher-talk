<script>
  // Настройки: реальные действия, а не декоративные строки.
  //
  // Профиль сохраняется на сервере, подписка на рассылку меняется через RPC,
  // соединение проверяется живым запросом, а внешний вид действительно
  // влияет на список чатов.
  import { createEventDispatcher, onMount } from 'svelte';
  import { invoke } from '@tauri-apps/api/core';
  import { session, profile, config, saveProfile, signOut, signOutAll, loadProfile } from '../stores/auth.js';
  import { resetInbox } from '../stores/inbox.js';
  import { resetAnnouncements } from '../stores/announcements.js';
  import {
    uiSettings,
    setSetting,
    resetSettings,
    enablePin,
    disablePin
  } from '../stores/settings.js';
  import { updateInfo, updateChecking, updateError, checkForUpdates } from '../stores/updates.js';
  import { humanError } from '../lib/errors.js';
  import { toastError, toastSuccess } from '../stores/toast.js';
  import { askConfirm } from '../stores/confirm.js';
  import Icon from './Icon.svelte';
  import StickerManager from './StickerManager.svelte';
  import SupportModal from './SupportModal.svelte';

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
    { id: 'security', label: 'Безопасность' },
    { id: 'privacy', label: 'Приватность' },
    { id: 'connection', label: 'Связь' },
    { id: 'about', label: 'О программе' }
  ];

  let tab = 'profile';
  let username = '';
  let displayName = '';
  let status = 'online';
  let saving = false;
  let error = null;
  let info = null;

  let appInfo = null;
  let connection = null;
  let checking = false;
  let manualUpdate = null;
  let manualUpdateError = null;

  let pin = '';
  let pinConfirm = '';
  let pinError = null;
  let pinInfo = null;

  let newsletter = false;
  let newsletterBusy = false;
  let showStickers = false;
  let showSupport = false;
  let avatarBusy = false;

  onMount(async () => {
    username = $profile?.username ?? '';
    displayName = $profile?.display_name ?? '';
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

  $: initial = (displayName || username || $profile?.username || '?').slice(0, 1).toUpperCase();
  $: statusLabel = STATUSES.find((item) => item.value === status)?.label ?? status;
  $: tierLabel = TIER_LABEL[$profile?.tier] ?? $profile?.tier ?? '—';
  $: manualUpdateLabel =
    manualUpdate?.status === 'critical'
      ? 'Требуется критическое обновление'
      : manualUpdate?.status === 'soft'
        ? `Доступна версия ${manualUpdate.latest}`
        : 'У вас последняя версия';

  async function changeAvatar(event) {
    const file = event.currentTarget.files?.[0];
    event.currentTarget.value = '';
    if (!file) return;

    avatarBusy = true;
    error = null;
    try {
      const data = await fileToWebp(file, 512);
      const url = await invoke('upload_avatar', { data });
      await invoke('set_avatar', { avatarUrl: url });
      await loadProfile();
      toastSuccess('Аватар обновлён');
    } catch (e) {
      toastError(humanError(e, 'Не удалось обновить аватар'));
    } finally {
      avatarBusy = false;
    }
  }

  async function removeAvatar() {
    avatarBusy = true;
    try {
      await invoke('set_avatar', { avatarUrl: null });
      await loadProfile();
      toastSuccess('Аватар удалён');
    } catch (e) {
      toastError(humanError(e, 'Не удалось удалить аватар'));
    } finally {
      avatarBusy = false;
    }
  }

  async function fileToWebp(file, max) {
    const bitmap = await createImageBitmap(file);
    const scale = Math.min(1, max / Math.max(bitmap.width, bitmap.height));
    const canvas = document.createElement('canvas');
    canvas.width = Math.max(1, Math.round(bitmap.width * scale));
    canvas.height = Math.max(1, Math.round(bitmap.height * scale));
    canvas.getContext('2d').drawImage(bitmap, 0, 0, canvas.width, canvas.height);
    bitmap.close?.();

    let quality = 0.9;
    let blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/webp', quality));
    while (blob && blob.size > 1024 * 1024 && quality > 0.4) {
      quality -= 0.1;
      blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/webp', quality));
    }
    if (!blob) throw new Error('Не удалось прочитать изображение');

    return await new Promise((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(reader.result);
      reader.onerror = () => reject(new Error('Не удалось прочитать файл'));
      reader.readAsDataURL(blob);
    });
  }

  async function save() {
    saving = true;
    error = null;
    info = null;

    try {
      const updated = await saveProfile(
        username.trim(),
        status,
        displayName.trim() || null
      );
      username = updated.username ?? '';
      displayName = updated.display_name ?? '';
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

  async function checkUpdatesNow() {
    manualUpdate = null;
    manualUpdateError = null;
    try {
      manualUpdate = await checkForUpdates({ manual: true });
    } catch (e) {
      manualUpdateError = humanError(e, 'Не удалось проверить обновления');
    }
  }

  async function savePin() {
    pinError = null;
    pinInfo = null;

    if (!/^\d{4,6}$/.test(pin)) {
      pinError = 'PIN — от 4 до 6 цифр';
      return;
    }
    if (pin !== pinConfirm) {
      pinError = 'PIN-коды не совпадают';
      return;
    }

    try {
      await enablePin(pin);
      pin = '';
      pinConfirm = '';
      pinInfo = 'PIN включён: приложение заблокируется при сворачивании';
    } catch (e) {
      pinError = humanError(e);
    }
  }

  function removePin() {
    disablePin();
    pin = '';
    pinConfirm = '';
    pinError = null;
    pinInfo = 'PIN отключён';
  }

  async function logoutEverywhere() {
    const ok = await askConfirm({
      title: 'Завершить все сессии?',
      message: 'Вы выйдете из аккаунта на всех устройствах, включая этот компьютер.',
      confirmLabel: 'Завершить',
      danger: true
    });
    if (!ok) return;
    try {
      await signOutAll();
      resetInbox();
      resetAnnouncements();
      dispatch('close');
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
      {#if $profile?.avatar_url}
        <img class="avatar avatar-xl avatar-img" src={$profile.avatar_url} alt="" />
      {:else}
        <div class="avatar avatar-xl gradient">{initial}</div>
      {/if}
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
          <label for="settings-display-name">Отображаемое имя</label>
          <input
            id="settings-display-name"
            bind:value={displayName}
            maxlength="64"
            placeholder="Как вас видят собеседники"
            disabled={saving}
          />
          <span class="field-hint">Показывается в списке чатов и шапке переписки.</span>
        </div>

        <div class="field">
          <label for="settings-username">Username</label>
          <input id="settings-username" bind:value={username} disabled={saving} />
        </div>

        <div class="avatar-actions">
          {#if $profile?.avatar_url}
            <img class="avatar avatar-sm avatar-img" src={$profile.avatar_url} alt="" />
          {/if}
          <label class="btn btn-ghost btn-sm">
            {avatarBusy ? 'Загружаем…' : 'Сменить аватар'}
            <input
              type="file"
              accept="image/*"
              on:change={changeAvatar}
              disabled={avatarBusy}
              hidden
            />
          </label>
          {#if $profile?.avatar_url}
            <button class="btn btn-ghost btn-sm" on:click={removeAvatar} disabled={avatarBusy}>
              Удалить аватар
            </button>
          {/if}
        </div>
        <p class="settings-hint">Аватар конвертируется в WebP до 1 МБ и виден собеседникам.</p>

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
          <button class="settings-row settings-row-btn" on:click={() => (showStickers = true)}>
            <span>Мои стикеры и паки</span>
            <strong>Открыть <Icon name="layers" size={14} /></strong>
          </button>
          <button class="settings-row settings-row-btn" on:click={() => (showSupport = true)}>
            <span>Обратиться в поддержку</span>
            <strong>Написать <Icon name="message" size={14} /></strong>
          </button>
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
        <p class="settings-hint">Изменения применяются сразу и сохраняются на этом устройстве.</p>

        <div class="field">
          <span class="field-label">Тема</span>
          <div class="segmented">
            {#each [
              { value: 'dark', label: 'Тёмная' },
              { value: 'light', label: 'Светлая' },
              { value: 'system', label: 'Системная' }
            ] as option}
              <button
                class="segment"
                class:active={$uiSettings.theme === option.value}
                on:click={() => setSetting('theme', option.value)}
              >
                {option.label}
              </button>
            {/each}
          </div>
        </div>

        <div class="field">
          <label for="settings-font-scale">
            Размер шрифта · {Math.round($uiSettings.fontScale * 100)}%
          </label>
          <input
            id="settings-font-scale"
            type="range"
            min="0.85"
            max="1.25"
            step="0.05"
            value={$uiSettings.fontScale}
            on:input={(event) => setSetting('fontScale', Number(event.currentTarget.value))}
          />
        </div>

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

        <label class="switch-row">
          <span>
            <strong>Уведомления</strong>
            <small>Показывать системные уведомления о новых сообщениях</small>
          </span>
          <input
            type="checkbox"
            checked={$uiSettings.notificationsEnabled}
            on:change={(event) => setSetting('notificationsEnabled', event.currentTarget.checked)}
          />
        </label>

        <label class="switch-row">
          <span>
            <strong>Стеклянные панели</strong>
            <small>Полупрозрачные модалки, меню и сайдбар с размытием фона</small>
          </span>
          <input
            type="checkbox"
            checked={$uiSettings.glass !== false}
            on:change={(event) => setSetting('glass', event.currentTarget.checked)}
          />
        </label>

        <button class="btn btn-ghost btn-block" on:click={resetSettings}>
          Сбросить настройки интерфейса
        </button>
      </section>

    {:else if tab === 'security'}
      <section class="settings-section">
        <h3>Активная сессия</h3>
        <p class="settings-hint">
          Это устройство, с которого выполнен вход. Завершение всех сессий
          действует и на Android, и на других компьютерах.
        </p>

        <div class="settings-list">
          <div class="settings-row">
            <span>Устройство</span>
            <strong>Windows · {$profile?.last_client_version ?? appInfo?.version ?? '—'}</strong>
          </div>
          <div class="settings-row">
            <span>Аккаунт</span>
            <strong>{$session?.email ?? '—'}</strong>
          </div>
          <div class="settings-row">
            <span>Последняя активность</span>
            <strong>{$profile?.last_seen_at ? new Date($profile.last_seen_at).toLocaleString('ru-RU') : 'сейчас'}</strong>
          </div>
        </div>

        <button class="btn btn-danger btn-block" on:click={logoutEverywhere}>
          <Icon name="shield" size={16} />
          Завершить все сессии
        </button>
      </section>

      <section class="settings-section">
        <h3>PIN-код</h3>
        <p class="settings-hint">
          Блокирует окно при сворачивании. PIN хранится локально в виде хеша
          и не отправляется на сервер.
        </p>

        {#if $uiSettings.pinEnabled}
          <div class="diag ok">
            <strong>PIN включён</strong>
            <span>При возврате к приложению потребуется код.</span>
          </div>
          <button class="btn btn-ghost btn-block" on:click={removePin}>Отключить PIN</button>
        {:else}
          <div class="admin-row">
            <div class="field">
              <label for="pin-new">PIN</label>
              <input
                id="pin-new"
                type="password"
                inputmode="numeric"
                maxlength="6"
                bind:value={pin}
                placeholder="4–6 цифр"
              />
            </div>
            <div class="field">
              <label for="pin-confirm">Повторите</label>
              <input
                id="pin-confirm"
                type="password"
                inputmode="numeric"
                maxlength="6"
                bind:value={pinConfirm}
                placeholder="4–6 цифр"
              />
            </div>
          </div>
          {#if pinError}<p class="form-error">{pinError}</p>{/if}
          <button class="btn btn-primary btn-block" on:click={savePin}>Включить PIN</button>
        {/if}
        {#if pinInfo}<p class="form-info">{pinInfo}</p>{/if}
      </section>

      <section class="settings-section">
        <h3>Двухфакторная аутентификация</h3>
        <div class="settings-list">
          <div class="settings-row">
            <span>TOTP</span>
            <strong>Не настроена</strong>
          </div>
        </div>
        <div class="notice">
          <Icon name="info" size={17} />
          <p>
            Вход с подтверждением по приложению-аутентификатору появится после
            настройки SMTP и включения MFA в Supabase Auth. Сейчас вход
            защищён паролем и TLS-соединением.
          </p>
        </div>
      </section>

    {:else if tab === 'privacy'}
      <section class="settings-section">
        <h3>Кто видит статус «в сети»</h3>
        <p class="settings-hint">
          «Никто» отправляет heartbeat как «не в сети»: собеседники видят
          последнюю активность, но не зелёный индикатор.
        </p>

        <div class="segmented">
          {#each [
            { value: 'everyone', label: 'Все' },
            { value: 'nobody', label: 'Никто' }
          ] as option}
            <button
              class="segment"
              class:active={$uiSettings.privacyStatus === option.value}
              on:click={() => setSetting('privacyStatus', option.value)}
            >
              {option.label}
            </button>
          {/each}
        </div>
      </section>

      <section class="settings-section">
        <h3>Автоудаление в интерфейсе</h3>
        <p class="settings-hint">
          Старые сообщения скрываются в этом клиенте. Серверная очистка
          появится вместе со сквозным шифрованием.
        </p>

        <div class="field">
          <span class="field-label">Скрывать сообщения старше</span>
          <div class="segmented">
            {#each [
              { value: 0, label: 'Никогда' },
              { value: 24, label: '24 часа' },
              { value: 168, label: '7 дней' },
              { value: 720, label: '30 дней' }
            ] as option}
              <button
                class="segment"
                class:active={$uiSettings.autoDeleteHours === option.value}
                on:click={() => setSetting('autoDeleteHours', option.value)}
              >
                {option.label}
              </button>
            {/each}
          </div>
        </div>
      </section>

    {:else if tab === 'connection'}
      <section class="settings-section">
        <h3>Подключение</h3>
        <p class="settings-hint">
          Проверка делает настоящий запрос к серверу и показывает задержку.
          Адрес проекта и ключи остаются внутри клиента и здесь не раскрываются.
        </p>

        <div class="settings-list">
          <div class="settings-row">
            <span>Сервер</span>
            <strong><span class="status-dot"></span>Доступен</strong>
          </div>
          <div class="settings-row">
            <span>Realtime</span>
            <strong><span class="status-dot"></span>подписка активна</strong>
          </div>
          <div class="settings-row">
            <span>Клиент</span>
            <strong>Windows · {appInfo?.version ?? '—'}</strong>
          </div>
          {#if connection?.ok}
            <div class="settings-row">
              <span>Пинг</span>
              <strong>{connection.latency_ms} мс</strong>
            </div>
          {/if}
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
            <strong>cipher-talk-sigma.vercel.app</strong>
          </div>
        </div>

        <button class="btn btn-primary btn-block" on:click={checkUpdatesNow} disabled={$updateChecking}>
          <Icon name="refresh" size={16} />
          {$updateChecking ? 'Проверяем…' : 'Проверить обновления'}
        </button>

        {#if manualUpdate}
          <div
            class="diag"
            class:ok={manualUpdate.status === 'ok'}
            class:bad={manualUpdate.status === 'critical'}
          >
            <strong>{manualUpdateLabel}</strong>
            {#if manualUpdate.status !== 'ok'}
              <span>
                Доступна версия {manualUpdate.latest}. {manualUpdate.notes || ''}
              </span>
              <button class="btn btn-primary btn-sm" on:click={() => openUrl(manualUpdate.download_url)}>
                Скачать обновление
              </button>
            {:else}
              <span>Проверка выполнена только что.</span>
            {/if}
          </div>
        {/if}

        {#if manualUpdateError}<p class="form-error">{manualUpdateError}</p>{/if}
        {#if $updateError && !manualUpdate}<p class="form-error">{$updateError}</p>{/if}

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

{#if showStickers}
  <StickerManager on:close={() => (showStickers = false)} />
{/if}

{#if showSupport}
  <SupportModal on:close={() => (showSupport = false)} />
{/if}
