<script>
  import { onMount } from 'svelte';
  import Icon from '../components/Icon.svelte';
  import { humanError } from '../lib/errors.js';
  import { timeAgo } from '../lib/format.js';
  import { count, rpc } from '../lib/supabase.js';
  import { roleLabel } from '../lib/roles.js';
  import { capabilities, session } from '../stores/session.js';
  import { toastError } from '../stores/toast.js';

  export let onNavigate = () => {};

  let loading = true;
  let metrics = null;
  let pendingStickers = 0;
  let openReports = 0;
  let users = 0;
  let minVersion = '—';
  let downloadUrl = '';
  let recent = [];
  let failed = false;

  onMount(load);

  async function load() {
    loading = true;
    failed = false;

    const [metricsResult, pendingResult, settingsResult, auditResult] = await Promise.allSettled([
      rpc('admin_metrics'),
      count('stickers', 'select=id&status=eq.pending'),
      rpc('admin_settings'),
      rpc('admin_audit_feed', { p_limit: 6 })
    ]);

    if (metricsResult.status === 'fulfilled' && metricsResult.value) {
      metrics = metricsResult.value;
      users = Number(metrics.users) || 0;
      openReports = Number(metrics.open_reports) || 0;
    } else {
      failed = true;
      const [usersCount, reportsCount] = await Promise.allSettled([
        count('profiles', 'select=id'),
        count('user_reports', 'select=id&status=in.(open,reviewing)')
      ]);
      if (usersCount.status === 'fulfilled') users = usersCount.value;
      if (reportsCount.status === 'fulfilled') openReports = reportsCount.value;
    }

    if (pendingResult.status === 'fulfilled') pendingStickers = pendingResult.value;
    else failed = true;

    if (settingsResult.status === 'fulfilled' && settingsResult.value) {
      const updates = settingsResult.value.updates || {};
      minVersion = updates.min_version || '0.0.0';
      downloadUrl = updates.download_url || '';
    }

    if (auditResult.status === 'fulfilled' && Array.isArray(auditResult.value)) {
      recent = auditResult.value;
    }

    if (failed) {
      const firstError =
        metricsResult.status === 'rejected'
          ? metricsResult.reason
          : pendingResult.status === 'rejected'
            ? pendingResult.reason
            : null;
      if (firstError) toastError(humanError(firstError, 'Часть данных не загрузилась'));
    }

    loading = false;
  }

  $: role = $capabilities?.role ? roleLabel($capabilities.role) : 'Staff';
  $: email = $session?.user?.email || '';
</script>

{#if loading}
  <div class="stat-grid">
    {#each [0, 1, 2, 3] as item}
      <div class="glass stat-card skeleton" aria-hidden="true"></div>
    {/each}
  </div>
{:else}
  <div class="stat-grid">
    <button class="glass stat-card stat-link" type="button" on:click={() => onNavigate('users')}>
      <span class="stat-icon"><Icon name="users" size={19} /></span>
      <span class="stat-label">Пользователи</span>
      <strong class="stat-value">{users.toLocaleString('ru-RU')}</strong>
      <span class="stat-note">
        {metrics?.new_users_24h != null ? `+${metrics.new_users_24h} за 24 ч` : 'Все аккаунты'}
      </span>
    </button>

    <button class="glass stat-card stat-link" type="button" on:click={() => onNavigate('reports')}>
      <span class="stat-icon stat-icon-warn"><Icon name="reports" size={19} /></span>
      <span class="stat-label">Открытые жалобы</span>
      <strong class="stat-value">{openReports.toLocaleString('ru-RU')}</strong>
      <span class="stat-note">open + reviewing</span>
    </button>

    <button class="glass stat-card stat-link" type="button" on:click={() => onNavigate('stickers')}>
      <span class="stat-icon stat-icon-alert"><Icon name="stickers" size={19} /></span>
      <span class="stat-label">Стикеры на модерации</span>
      <strong class="stat-value">{pendingStickers.toLocaleString('ru-RU')}</strong>
      <span class="stat-note">status = pending</span>
    </button>

    <button class="glass stat-card stat-link" type="button" on:click={() => onNavigate('settings')}>
      <span class="stat-icon stat-icon-accent"><Icon name="shield" size={19} /></span>
      <span class="stat-label">Минимальная версия</span>
      <strong class="stat-value stat-version">{minVersion}</strong>
      <span class="stat-note">{downloadUrl ? 'Ссылка на загрузку задана' : 'Ссылка не задана'}</span>
    </button>
  </div>

  <div class="overview-grid">
    <section class="glass panel">
      <div class="panel-head">
        <div>
          <h2>Ваш доступ</h2>
          <p>Права определяются сервером при входе.</p>
        </div>
        <span class="pill pill-accent">{role}</span>
      </div>

      <div class="identity-row">
        <span class="identity-avatar">{(email || 'S').slice(0, 1).toUpperCase()}</span>
        <div>
          <strong>{email || 'staff'}</strong>
          <p>Вес роли: {$capabilities?.weight ?? 0}</p>
        </div>
      </div>

      <div class="cap-list">
        <span class:on={$capabilities?.can_ban} class="cap">Бан</span>
        <span class:on={$capabilities?.can_mute} class="cap">Мут</span>
        <span class:on={$capabilities?.can_warn} class="cap">Варн</span>
        <span class:on={$capabilities?.can_manage_announcements} class="cap">Объявления</span>
        <span class:on={$capabilities?.can_settings} class="cap">Настройки</span>
        <span class:on={$capabilities?.can_kill_switch} class="cap">Kill switch</span>
      </div>

      {#if metrics}
        <div class="mini-grid">
          <div>
            <span>Активны за 5 мин</span>
            <strong>{metrics.active_sessions ?? 0}</strong>
          </div>
          <div>
            <span>Сообщений за 24 ч</span>
            <strong>{metrics.messages_24h ?? 0}</strong>
          </div>
          <div>
            <span>Диалогов</span>
            <strong>{metrics.conversations ?? 0}</strong>
          </div>
          <div>
            <span>Сотрудников</span>
            <strong>{metrics.staff ?? 0}</strong>
          </div>
        </div>
      {/if}
    </section>

    <section class="glass panel">
      <div class="panel-head">
        <div>
          <h2>Последние действия</h2>
          <p>Свежие записи журнала аудита.</p>
        </div>
        <button class="btn btn-ghost btn-sm" type="button" on:click={() => onNavigate('audit')}>Весь журнал</button>
      </div>

      {#if recent.length === 0}
        <div class="empty small">
          <Icon name="audit" size={22} />
          <p>Пока нет записей.</p>
        </div>
      {:else}
        <ul class="activity-list">
          {#each recent as entry (entry.id)}
            <li>
              <span class="activity-dot"></span>
              <div>
                <strong>{entry.action_label || entry.action_type}</strong>
                <p>
                  {entry.admin_username || 'система'}
                  {#if entry.target_username}→ {entry.target_username}{/if}
                  {#if entry.details}· {entry.details}{/if}
                </p>
              </div>
              <time>{timeAgo(entry.created_at)}</time>
            </li>
          {/each}
        </ul>
      {/if}
    </section>
  </div>
{/if}
