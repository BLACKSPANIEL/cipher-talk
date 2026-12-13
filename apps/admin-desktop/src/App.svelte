<script>
  import { onMount } from 'svelte';
  import TitleBar from './components/TitleBar.svelte';
  import Toasts from './components/Toasts.svelte';
  import ConfirmModal from './components/ConfirmModal.svelte';
  import Sidebar from './components/Sidebar.svelte';
  import Login from './components/Login.svelte';
  import Denied from './components/Denied.svelte';
  import Overview from './routes/Overview.svelte';
  import Users from './routes/Users.svelte';
  import Reports from './routes/Reports.svelte';
  import Stickers from './routes/Stickers.svelte';
  import Settings from './routes/Settings.svelte';
  import KillSwitch from './routes/KillSwitch.svelte';
  import Support from './routes/Support.svelte';
  import Roles from './routes/Roles.svelte';
  import Audit from './routes/Audit.svelte';
  import { APP_VERSION } from './lib/config.js';
  import { roleLabel } from './lib/roles.js';
  import { onAuthExpired } from './lib/supabase.js';
  import { loadRoles } from './stores/roles.js';
  import {
    accessDenied,
    booting,
    capabilities,
    initSession,
    session
  } from './stores/session.js';
  import { toastError } from './stores/toast.js';

  const meta = {
    overview: {
      title: 'Обзор',
      subtitle: 'Сводка по сообществу и очереди модерации.'
    },
    users: {
      title: 'Пользователи',
      subtitle: 'Поиск аккаунтов, блокировки, муты и предупреждения.'
    },
    reports: {
      title: 'Жалобы',
      subtitle: 'Разбор обращений и фиксация решений.'
    },
    stickers: {
      title: 'Стикеры',
      subtitle: 'Модерация UGC-стикеров и стикер-паков.'
    },
    settings: {
      title: 'Настройки',
      subtitle: 'Объявления, версия клиентов и опасные операции.'
    },
    killswitch: {
      title: 'Kill Switch',
      subtitle: 'Принудительное обновление клиентов ниже 1.4.0.'
    },
    support: {
      title: 'Поддержка',
      subtitle: 'Обращения пользователей, ответы и статусы.'
    },
    roles: {
      title: 'Роли',
      subtitle: 'Кастомные роли и права (только owner).'
    },
    audit: {
      title: 'Аудит',
      subtitle: 'Журнал действий команды.'
    }
  };

  let tab = 'overview';

  $: current = meta[tab] ?? meta.overview;
  $: badge = $capabilities?.badge || roleLabel($capabilities?.role) || 'Staff';

  onMount(() => {
    onAuthExpired(() => {
      session.set(null);
      capabilities.set(null);
      accessDenied.set(false);
      toastError('Сессия истекла. Войдите снова.');
    });

    // Права и роли загружаются один раз для всех вкладок: hasPermission/can
    // читают roles.permissions, а не жёстко заданные роли.
    initSession().finally(() => loadRoles());
  });

  function navigate(next) {
    tab = next;
  }
</script>

<TitleBar />
<Toasts />
<ConfirmModal />

{#if $booting}
  <div class="boot-screen">
    <span class="spinner"></span>
    <p>Загружаем панель…</p>
  </div>
{:else if $accessDenied}
  <Denied />
{:else if !$session}
  <Login />
{:else}
  <div class="shell">
    <Sidebar active={tab} onNavigate={navigate} />

    <main class="main">
      <div class="page-head">
        <div>
          <p class="kicker">Cipher Talk Admin</p>
          <h1>{current.title}</h1>
          <p>{current.subtitle}</p>
        </div>
        <div class="page-head-side">
          <span class="pill pill-accent">{badge}</span>
          <span class="pill">v{APP_VERSION}</span>
        </div>
      </div>

      <div class="page-body">
        {#if tab === 'overview'}
          <Overview onNavigate={navigate} />
        {:else if tab === 'users'}
          <Users />
        {:else if tab === 'reports'}
          <Reports />
        {:else if tab === 'stickers'}
          <Stickers />
        {:else if tab === 'settings'}
          <Settings />
        {:else if tab === 'killswitch'}
          <KillSwitch />
        {:else if tab === 'support'}
          <Support />
        {:else if tab === 'roles'}
          <Roles />
        {:else if tab === 'audit'}
          <Audit />
        {/if}
      </div>
    </main>
  </div>
{/if}
