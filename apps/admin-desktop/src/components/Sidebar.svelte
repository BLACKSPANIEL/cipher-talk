<script>
  import { APP_VERSION } from '../lib/config.js';
  import { humanError } from '../lib/errors.js';
  import { roleLabel } from '../lib/roles.js';
  import { capabilities, logout, session } from '../stores/session.js';
  import { toastError } from '../stores/toast.js';
  import Icon from './Icon.svelte';

  export let active = 'overview';
  export let onNavigate = () => {};

  const allItems = [
    { id: 'overview', label: 'Обзор', icon: 'overview' },
    { id: 'users', label: 'Пользователи', icon: 'users' },
    { id: 'reports', label: 'Жалобы', icon: 'reports' },
    { id: 'stickers', label: 'Стикеры', icon: 'stickers' },
    { id: 'support', label: 'Поддержка', icon: 'support', minWeight: 20 },
    { id: 'roles', label: 'Роли', icon: 'roles', ownerOnly: true },
    { id: 'settings', label: 'Настройки', icon: 'settings' },
    { id: 'killswitch', label: 'Kill Switch', icon: 'shield' },
    { id: 'audit', label: 'Аудит', icon: 'audit' }
  ];

  $: weight = $capabilities?.weight ?? 0;
  $: isOwner = Boolean($capabilities?.is_owner || weight >= 100);
  $: items = allItems.filter(
    (item) => (!item.minWeight || weight >= item.minWeight) && (!item.ownerOnly || isOwner)
  );

  let signingOut = false;

  async function handleLogout() {
    signingOut = true;
    try {
      await logout();
    } catch (error) {
      toastError(humanError(error, 'Не удалось выйти'));
    } finally {
      signingOut = false;
    }
  }

  $: email = $session?.user?.email || 'staff';
  $: badge = $capabilities?.badge || roleLabel($capabilities?.role) || 'Staff';
</script>

<aside class="sidebar">
  <div class="sidebar-brand">
    <span class="brand-mark">C</span>
    <div class="brand-copy">
      <strong>Cipher Talk</strong>
      <span>Admin console</span>
    </div>
  </div>

  <nav class="nav">
    {#each items as item}
      <button
        class="nav-item"
        class:active={active === item.id}
        type="button"
        on:click={() => onNavigate(item.id)}
      >
        <Icon name={item.icon} size={18} />
        <span>{item.label}</span>
      </button>
    {/each}
  </nav>

  <div class="sidebar-foot">
    <div class="who">
      <span class="who-avatar">{(email || 'S').slice(0, 1).toUpperCase()}</span>
      <div class="who-copy">
        <strong title={email}>{email}</strong>
        <span class="role-chip">{badge}</span>
      </div>
    </div>
    <button class="btn btn-ghost btn-block" type="button" on:click={handleLogout} disabled={signingOut}>
      <Icon name="logout" size={16} />
      {signingOut ? 'Выход…' : 'Выйти'}
    </button>
    <p class="sidebar-version">Версия {APP_VERSION}</p>
  </div>
</aside>
