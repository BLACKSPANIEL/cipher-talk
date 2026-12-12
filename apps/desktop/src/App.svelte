<script>
  import { onMount, onDestroy } from 'svelte';
  import { invoke } from '@tauri-apps/api/core';
  import {
    session,
    profile,
    config,
    loadConfig,
    restoreSession,
    loadProfile,
    signIn,
    signUp
  } from './stores/auth.js';
  import ChatList from './components/ChatList.svelte';
  import ChatWindow from './components/ChatWindow.svelte';
  import TitleBar from './components/TitleBar.svelte';
  import SettingsModal from './components/SettingsModal.svelte';
  import AnnouncementBanner from './components/AnnouncementBanner.svelte';
  import UpdateBanner from './components/UpdateBanner.svelte';
  import CriticalUpdateOverlay from './components/CriticalUpdateOverlay.svelte';
  import UpdatesModal from './components/UpdatesModal.svelte';
  import AdminPanel from './components/AdminPanel.svelte';
  import PinLock from './components/PinLock.svelte';
  import Toasts from './components/Toasts.svelte';
  import ConfirmDialog from './components/ConfirmDialog.svelte';
  import Icon from './components/Icon.svelte';
  import { loadAnnouncements, resetAnnouncements } from './stores/announcements.js';
  import { resetInbox } from './stores/inbox.js';
  import { toastError } from './stores/toast.js';
  import { checkForUpdates } from './stores/updates.js';
  import { uiSettings } from './stores/settings.js';

  const STATUS_LABELS = {
    online: 'Онлайн',
    away: 'Отошёл',
    offline: 'Не в сети'
  };

  let ready = false;
  let mode = 'login';
  let email = '';
  let password = '';
  let confirm = '';
  let username = '';
  let busy = false;
  let formError = null;
  let formInfo = null;
  let newsletter = true;
  let heartbeatTimer = null;
  let updateTimer = null;

  let selected = null;
  let showSettings = false;
  let showUpdates = false;
  let showAdmin = false;
  let locked = false;

  $: myStatus = STATUS_LABELS[$profile?.status] ?? 'Онлайн';
  $: myInitial = ($profile?.username ?? '?').slice(0, 1).toUpperCase();
  $: if (!$session) {
    selected = null;
    showSettings = false;
    showUpdates = false;
    showAdmin = false;
    stopHeartbeat();
  }

  function stopHeartbeat() {
    if (heartbeatTimer) {
      clearInterval(heartbeatTimer);
      heartbeatTimer = null;
    }
  }

  // При «Никто» heartbeat уходит как offline: others see last seen, not green.
  function presenceStatus() {
    if ($uiSettings.privacyStatus === 'nobody') return 'offline';
    return $profile?.status ?? 'online';
  }

  function onVisibilityChange() {
    if (document.hidden && $uiSettings.pinEnabled) {
      locked = true;
    }
  }

  // Проверка обновлений при запуске и каждые 6 часов. Выполняется и на
  // экране входа: старые клиенты должны увидеть critical-блокировку сразу.
  function startUpdateChecks() {
    if (updateTimer) clearInterval(updateTimer);
    checkForUpdates().catch(() => {});
    updateTimer = setInterval(() => checkForUpdates().catch(() => {}), 6 * 60 * 60 * 1000);
  }

  // Раз в минуту отмечаемся в сети. Если приложение закрыли, отметка
  // перестаёт обновляться, и другие клиенты видят «не в сети».
  function startHeartbeat() {
    stopHeartbeat();
    const beat = () => {
      invoke('heartbeat_presence', { status: presenceStatus() }).catch(() => {});
    };
    beat();
    heartbeatTimer = setInterval(beat, 60_000);
  }

  async function startRealtime() {
    try {
      await invoke('subscribe_messages', { conversationId: '*' });
    } catch (e) {
      console.error('realtime', e);
    }
  }

  async function afterLogin() {
    try {
      await loadProfile();
      await loadAnnouncements();
      startHeartbeat();
      await startRealtime();
    } catch (e) {
      formError = String(e);
    }
  }

  async function submit() {
    formError = null;
    formInfo = null;

    if (!email.includes('@')) {
      formError = 'Похоже, email указан неверно';
      return;
    }
    if (password.length < 6) {
      formError = 'Пароль должен быть не короче 6 символов';
      return;
    }
    if (mode === 'register' && password !== confirm) {
      formError = 'Пароли не совпадают';
      return;
    }
    if (mode === 'register' && !/^[a-z0-9_]{3,32}$/.test(username.trim().toLowerCase())) {
      formError = 'Username: 3–32 символа, только a-z, 0-9 и _';
      return;
    }

    busy = true;

    try {
      if (mode === 'login') {
        await signIn(email, password);
        await afterLogin();
      } else {
        const created = await signUp(
          email,
          password,
          username.trim().toLowerCase(),
          newsletter
        );
        if (created) {
          await afterLogin();
        } else {
          formInfo = 'Аккаунт создан. Подтвердите email по ссылке из письма, затем войдите.';
          mode = 'login';
        }
      }

      password = '';
      confirm = '';
    } catch (e) {
      formError = String(e);
    } finally {
      busy = false;
    }
  }

  async function onSessionExpired() {
    toastError('Сессия истекла — войдите снова.');
    try {
      await signOut();
    } catch {
      // сессия уже очищена в Rust
    }
    resetInbox();
    resetAnnouncements();
    selected = null;
  }

  onMount(async () => {
    if ($uiSettings.pinEnabled) locked = true;
    document.addEventListener('visibilitychange', onVisibilityChange);
    window.addEventListener('cipher:session-expired', onSessionExpired);

    await loadConfig();

    if ($config.configured) {
      // Объявления и проверку версии грузим до входа: старый клиент должен
      // увидеть новость/блокировку сразу, а не только после авторизации.
      await loadAnnouncements();
      startUpdateChecks();

      try {
        const current = await restoreSession();
        if (current) await afterLogin();
      } catch (e) {
        console.error('restore', e);
      }
    }

    ready = true;
  });

  onDestroy(() => {
    stopHeartbeat();
    if (updateTimer) clearInterval(updateTimer);
    document.removeEventListener('visibilitychange', onVisibilityChange);
    window.removeEventListener('cipher:session-expired', onSessionExpired);
  });
</script>

<TitleBar />

{#if ready && $config.configured}
  <UpdateBanner />
  <AnnouncementBanner on:open={() => (showUpdates = true)} />
{/if}

<div class="app-body">
  {#if !ready}
    <div class="auth-screen auth-screen-single">
      <div class="spinner"></div>
    </div>
  {:else if !$config.configured}
    <div class="auth-screen">
      <section class="auth-brand">
        <div class="auth-brand-top">
          <div class="brand-lockup">
            <span class="brand-mark">C</span>
            <div>
              <strong>Cipher Talk</strong>
              <span>private messenger</span>
            </div>
          </div>
          <span class="auth-badge"><Icon name="alert" size={14} />Настройка</span>
        </div>

        <div class="auth-copy">
          <p class="eyebrow">Первый запуск</p>
          <h2>Остался один шаг до связи.</h2>
          <p>Приложению нужны адрес проекта Supabase и публичный ключ. Секретные ключи в клиент не попадают.</p>

          <ul class="auth-points">
            <li>
              <span class="point-icon"><Icon name="lock" size={15} /></span>
              <div><strong>Только публичный ключ</strong><span>Service-role и секреты храните отдельно.</span></div>
            </li>
            <li>
              <span class="point-icon"><Icon name="user" size={15} /></span>
              <div><strong>Один аккаунт</strong><span>Android и Windows используют общую базу.</span></div>
            </li>
          </ul>
        </div>

        <div class="auth-visual" aria-hidden="true">
          <svg viewBox="0 0 260 180">
            <g fill="none" stroke="rgba(74,222,128,.18)">
              <rect x="20" y="20" width="100" height="100" rx="28" transform="rotate(-12 70 70)" />
              <rect x="36" y="36" width="68" height="68" rx="20" transform="rotate(-12 70 70)" />
            </g>
            <g fill="none" stroke="rgba(96,165,250,.18)">
              <circle cx="196" cy="52" r="34" />
              <circle cx="196" cy="52" r="22" />
            </g>
            <path d="M24 140h52M24 152h84M24 164h36" stroke="rgba(255,255,255,.08)" stroke-width="2" stroke-linecap="round" />
            <rect x="88" y="95" width="64" height="52" rx="16" fill="rgba(74,222,128,.12)" stroke="rgba(74,222,128,.35)" />
            <path d="M104 95V84a16 16 0 0 1 32 0v11" fill="none" stroke="rgba(74,222,128,.5)" stroke-width="3" stroke-linecap="round" />
            <circle cx="120" cy="120" r="5" fill="#4ADE80" />
          </svg>
        </div>
      </section>

      <section class="auth-panel">
        <div class="auth-card">
          <div class="auth-inline-brand">
            <span class="brand-mark">C</span>
            <strong>Cipher Talk</strong>
          </div>

          <p class="eyebrow">Конфигурация</p>
          <h1>Нужна настройка</h1>
          <p class="subtitle">Приложение не нашло ключи Supabase.</p>

          <p class="muted">
            Для сборки из исходников создайте файл
            <strong>apps/desktop/.env</strong> рядом с package.json:
          </p>

          <pre class="config-hint">SUPABASE_URL=&lt;адрес проекта из Dashboard&gt;
SUPABASE_ANON_KEY=&lt;публичный anon key&gt;</pre>

          <p class="muted" style="margin-top:14px">
            Ключи лежат в Supabase Dashboard → Project Settings → API.
            Готовый EXE уже содержит публичные ключи; собственный
            <strong>.env</strong> рядом с EXE или в
            <strong>%APPDATA%\CipherTalk</strong> переопределяет их.
          </p>

          {#if $config.message}
            <p class="form-error">{$config.message}</p>
          {/if}
        </div>
      </section>
    </div>
  {:else if !$session}
    <div class="auth-screen">
      <section class="auth-brand">
        <div class="auth-brand-top">
          <div class="brand-lockup">
            <span class="brand-mark">C</span>
            <div>
              <strong>Cipher Talk</strong>
              <span>private messenger</span>
            </div>
          </div>
          <span class="auth-badge"><Icon name="shield" size={14} />MVP · TLS</span>
        </div>

        <div class="auth-copy">
          <p class="eyebrow">Личный мессенджер</p>
          <h2>Разговоры, которые остаются между вами.</h2>
          <p>Один аккаунт для Windows и Android. Без ленты, рекламы и лишнего шума.</p>

          <ul class="auth-points">
            <li>
              <span class="point-icon"><Icon name="message" size={15} /></span>
              <div><strong>Личные чаты</strong><span>По username, без публичных профилей.</span></div>
            </li>
            <li>
              <span class="point-icon"><Icon name="lock" size={15} /></span>
              <div><strong>Транспорт TLS</strong><span>E2E-шифрование — следующий этап.</span></div>
            </li>
            <li>
              <span class="point-icon"><Icon name="shield" size={15} /></span>
              <div><strong>Честный MVP</strong><span>Без групп, файлов и звонков — пока.</span></div>
            </li>
          </ul>
        </div>

        <div class="auth-visual" aria-hidden="true">
          <svg viewBox="0 0 260 180">
            <g fill="none" stroke="rgba(74,222,128,.18)">
              <rect x="20" y="20" width="100" height="100" rx="28" transform="rotate(-12 70 70)" />
              <rect x="36" y="36" width="68" height="68" rx="20" transform="rotate(-12 70 70)" />
            </g>
            <g fill="none" stroke="rgba(96,165,250,.18)">
              <circle cx="196" cy="52" r="34" />
              <circle cx="196" cy="52" r="22" />
            </g>
            <path d="M24 140h52M24 152h84M24 164h36" stroke="rgba(255,255,255,.08)" stroke-width="2" stroke-linecap="round" />
            <rect x="88" y="95" width="64" height="52" rx="16" fill="rgba(74,222,128,.12)" stroke="rgba(74,222,128,.35)" />
            <path d="M104 95V84a16 16 0 0 1 32 0v11" fill="none" stroke="rgba(74,222,128,.5)" stroke-width="3" stroke-linecap="round" />
            <circle cx="120" cy="120" r="5" fill="#4ADE80" />
          </svg>
        </div>
      </section>

      <section class="auth-panel">
        <div class="auth-card">
          <div class="auth-inline-brand">
            <span class="brand-mark">C</span>
            <strong>Cipher Talk</strong>
          </div>

          <p class="eyebrow">{mode === 'login' ? 'Вход в аккаунт' : 'Регистрация'}</p>
          <h1>{mode === 'login' ? 'С возвращением' : 'Создать аккаунт'}</h1>
          <p class="subtitle">{mode === 'login' ? 'Твои разговоры. Только твои.' : 'Один аккаунт для Android и Windows.'}</p>

          {#if mode === 'register'}
            <div class="field">
              <label for="username">Username</label>
              <input id="username" bind:value={username} placeholder="cipher_user" disabled={busy} />
              <span class="field-hint">Латиница, цифры и _, от 3 до 32 символов</span>
            </div>
          {/if}

          <div class="field">
            <label for="email">Email</label>
            <input id="email" type="email" bind:value={email} placeholder="you@example.com" disabled={busy} />
          </div>

          <div class="field">
            <label for="password">Пароль</label>
            <input id="password" type="password" bind:value={password} placeholder="Минимум 6 символов" disabled={busy} />
          </div>

          {#if mode === 'register'}
            <div class="field">
              <label for="confirm">Повторите пароль</label>
              <input id="confirm" type="password" bind:value={confirm} disabled={busy} />
            </div>

            <label class="check-row">
              <input type="checkbox" bind:checked={newsletter} disabled={busy} />
              <span>Присылать новости проекта и обновления на email</span>
            </label>
          {/if}

          {#if formError}<p class="form-error">{formError}</p>{/if}
          {#if formInfo}<p class="form-info">{formInfo}</p>{/if}

          <button class="btn btn-primary btn-block btn-lg" on:click={submit} disabled={busy}>
            {busy ? 'Подождите…' : mode === 'login' ? 'Войти' : 'Зарегистрироваться'}
          </button>

          <p class="auth-switch">
            {mode === 'login' ? 'Нет аккаунта?' : 'Уже есть аккаунт?'}
            <button
              on:click={() => {
                mode = mode === 'login' ? 'register' : 'login';
                formError = null;
                formInfo = null;
              }}
            >
              {mode === 'login' ? 'Создать' : 'Войти'}
            </button>
          </p>

          <p class="auth-foot">
            MVP: сообщения хранятся на сервере. Сквозное шифрование — следующий этап.
          </p>
        </div>
      </section>
    </div>
  {:else}
    <div class="app-shell">
      <aside class="sidebar">
        <ChatList
          activeId={selected?.id ?? null}
          myId={$session.user_id}
          on:select={(event) => (selected = event.detail)}
          on:deleted={(event) => {
            if (selected?.id === event.detail) selected = null;
          }}
        />

        <div class="sidebar-user">
          <button class="user-card" on:click={() => (showSettings = true)}>
            <span class="avatar avatar-sm gradient">{myInitial}</span>
            <span class="user-meta">
              <strong>@{$profile?.username ?? 'профиль'}</strong>
              <small>{myStatus}</small>
            </span>
            <Icon name="settings" size={17} />
          </button>
        </div>
      </aside>

      <main class="chat">
        {#if selected}
          {#key selected.id}
            <ChatWindow conversation={selected} myId={$session.user_id} />
          {/key}
        {:else}
          <div class="empty">
            <div class="empty-inner">
              <div class="empty-art">
                <svg viewBox="0 0 120 120" aria-hidden="true">
                  <g fill="none" stroke="rgba(255,255,255,.1)">
                    <rect x="14" y="14" width="92" height="92" rx="26" transform="rotate(-10 60 60)" />
                    <rect x="26" y="26" width="68" height="68" rx="20" transform="rotate(-10 60 60)" />
                  </g>
                  <path d="M38 54a22 22 0 1 1 38 15l3 12-13-4a22 22 0 0 1-28-23z" fill="rgba(74,222,128,.14)" stroke="rgba(74,222,128,.55)" stroke-width="2" />
                  <path d="M50 58h20M50 66h12" stroke="rgba(134,239,172,.8)" stroke-width="2" stroke-linecap="round" />
                </svg>
              </div>
              <h2>Выберите чат</h2>
              <p>Или найдите собеседника по username — переписка начнётся сразу.</p>
            </div>
          </div>
        {/if}
      </main>
    </div>
  {/if}
</div>

{#if showSettings && $session}
  <SettingsModal
    on:close={() => (showSettings = false)}
    on:updates={() => {
      showSettings = false;
      showUpdates = true;
    }}
    on:admin={() => {
      showSettings = false;
      showAdmin = true;
    }}
  />
{/if}

{#if showUpdates}
  <UpdatesModal on:close={() => (showUpdates = false)} />
{/if}

{#if showAdmin && $profile?.is_admin}
  <AdminPanel on:close={() => (showAdmin = false)} />
{/if}

{#if locked && $uiSettings.pinEnabled && $session}
  <PinLock on:unlock={() => (locked = false)} />
{/if}

<CriticalUpdateOverlay />
<Toasts />
<ConfirmDialog />
