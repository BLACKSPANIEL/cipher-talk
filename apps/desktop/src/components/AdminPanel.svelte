<script>
  // Панель администрирования: обзор, объявления и обновления, пользователи,
  // жалобы, системные настройки и журнал аудита.
  //
  // Все операции идут через Tauri-команды, а реальные права проверяет
  // PostgreSQL через RLS и security definer RPC. Фронтенд лишь скрывает UI.
  import { createEventDispatcher, onMount } from 'svelte';
  import { invoke } from '@tauri-apps/api/core';
  import { profile } from '../stores/auth.js';
  import { loadAnnouncements } from '../stores/announcements.js';
  import { checkForUpdates } from '../stores/updates.js';
  import { humanError } from '../lib/errors.js';
  import Icon from './Icon.svelte';

  const dispatch = createEventDispatcher();

  const SEVERITIES = [
    { value: 'news', label: 'Новость' },
    { value: 'soft', label: 'Обновление (Soft)' },
    { value: 'critical', label: 'Обновление (Critical)' }
  ];
  const PLATFORMS = [
    { value: 'all', label: 'Все платформы' },
    { value: 'windows', label: 'Windows' },
    { value: 'android', label: 'Android' },
    { value: 'web', label: 'Web' }
  ];
  const TIERS = ['free', 'plus', 'elite'];
  const TIER_LABEL = { free: 'Базовый', plus: 'Расширенный', elite: 'Полный' };
  const ROLES = ['user', 'moderator', 'admin', 'senior_admin', 'zga', 'ga'];
  const ROLE_LABEL = {
    user: 'Пользователь',
    moderator: 'Модератор',
    admin: 'Админ',
    senior_admin: 'Старший админ',
    zga: 'ЗГА',
    ga: 'ГА'
  };
  const ROLE_RANK = { user: 0, moderator: 1, admin: 2, senior_admin: 3, zga: 4, ga: 5 };

  const REPORT_REASON_LABEL = {
    spam: 'Спам и реклама',
    abuse: 'Оскорбления и угрозы',
    fraud: 'Мошенничество',
    other: 'Другое'
  };
  const REPORT_STATUS_LABEL = {
    open: 'Открыта',
    reviewing: 'В работе',
    resolved: 'Решена',
    dismissed: 'Отклонена'
  };
  const REPORT_FILTERS = [
    { value: 'active', label: 'Активные' },
    { value: 'resolved', label: 'Решённые' },
    { value: 'dismissed', label: 'Отклонённые' },
    { value: 'all', label: 'Все' }
  ];

  const ACTION_LABEL = {
    kill_switch: 'Kill switch',
    setting_changed: 'Изменение настройки',
    user_banned: 'Бан пользователя',
    user_unbanned: 'Разбан пользователя',
    user_muted: 'Мут пользователя',
    user_unmuted: 'Снятие мута',
    user_blocked: 'Блокировка',
    user_unblocked: 'Разблокировка',
    role_changed: 'Смена роли',
    tier_changed: 'Смена уровня',
    announcement_created: 'Объявление создано',
    announcement_updated: 'Объявление изменено',
    announcement_deleted: 'Объявление удалено'
  };

  function roleRank(role) {
    return ROLE_RANK[role] ?? 0;
  }

  function roleOf(user) {
    return user.role ?? (user.is_admin ? 'admin' : 'user');
  }

  function presence(user) {
    if (user.status === 'away') return 'Отошёл';
    const seen = user.last_seen_at ? Date.parse(user.last_seen_at) : 0;
    if (!seen) return user.status === 'offline' ? 'Не в сети' : 'В сети';
    return Date.now() - seen < 2 * 60 * 1000 ? 'В сети' : 'Не в сети';
  }

  function isMuted(user) {
    return Boolean(user.muted_until && Date.parse(user.muted_until) > Date.now());
  }

  $: actorRole = $profile?.role ?? ($profile?.is_admin ? 'admin' : 'user');
  $: actorRank = roleRank(actorRole);
  $: canModerate = actorRank >= 2;
  $: canSettings = actorRank >= 4;

  function canChangeRole(user) {
    if (user.id === $profile?.id) return false;
    return actorRank >= 5 || roleRank(roleOf(user)) < actorRank;
  }

  function canChangeTier(user) {
    if (user.id === $profile?.id) return actorRank >= 5;
    return actorRank >= 5 || roleRank(roleOf(user)) < actorRank;
  }

  function canModerateUser(user) {
    if (user.id === $profile?.id) return false;
    return actorRank >= 5 || roleRank(roleOf(user)) < actorRank;
  }

  let tab = 'overview';
  let metrics = null;
  let notices = [];
  let users = [];
  let reports = [];
  let reportFilter = 'active';
  let reportNotes = {};
  let loading = true;
  let busy = false;
  let error = null;
  let info = null;

  let userSearch = '';
  let settings = null;
  let settingsBusy = false;
  let stopWordsText = '';
  let auditLogs = [];

  let editingId = null;
  let form = emptyForm();

  function emptyForm() {
    return {
      title: '',
      body: '',
      kind: 'info',
      severity: 'news',
      platform: 'all',
      target_version: '',
      min_version: '',
      download_url: '',
      is_active: true,
      starts_at: '',
      ends_at: ''
    };
  }

  onMount(refreshAll);

  async function refreshAll() {
    loading = true;
    error = null;
    try {
      const [m, n, u, r] = await Promise.all([
        invoke('admin_metrics'),
        invoke('list_announcements'),
        invoke('admin_list_users'),
        invoke('list_reports')
      ]);
      metrics = m;
      notices = n ?? [];
      users = u ?? [];
      reports = r ?? [];
    } catch (e) {
      error = humanError(e);
    } finally {
      loading = false;
    }
  }

  async function switchTab(next) {
    tab = next;
    info = null;
    error = null;
    try {
      if (next === 'overview') metrics = await invoke('admin_metrics');
      if (next === 'announcements') {
        notices = await invoke('list_announcements');
        await loadAnnouncements();
      }
      if (next === 'users') users = await invoke('admin_list_users');
      if (next === 'reports') reports = await invoke('list_reports');
      if (next === 'settings') await loadSettings();
      if (next === 'audit') auditLogs = await invoke('admin_audit_logs', { limit: 150 });
    } catch (e) {
      error = humanError(e);
    }
  }

  function startCreate() {
    editingId = null;
    form = emptyForm();
    info = null;
    error = null;
  }

  function startEdit(item) {
    editingId = item.id;
    form = {
      title: item.title,
      body: item.body,
      kind: item.kind,
      severity: item.severity ?? 'news',
      platform: item.platform ?? 'all',
      target_version: item.target_version ?? '',
      min_version: item.min_version ?? '',
      download_url: item.download_url ?? '',
      is_active: item.is_active,
      starts_at: toLocalInput(item.starts_at),
      ends_at: toLocalInput(item.ends_at)
    };
    info = null;
    error = null;
  }

  function onSeverityChange() {
    if (form.severity === 'critical') form.kind = 'incident';
    else if (form.severity === 'soft') form.kind = 'update';
    else form.kind = 'info';
  }

  async function saveNotice() {
    if (!form.title.trim() || !form.body.trim()) {
      error = 'Заполните заголовок и текст объявления';
      return;
    }
    if (form.severity !== 'news' && !form.target_version.trim()) {
      error = 'Для обновления укажите версию, которую нужно установить';
      return;
    }

    busy = true;
    error = null;
    info = null;
    try {
      await invoke('save_announcement', {
        id: editingId,
        title: form.title.trim(),
        body: form.body.trim(),
        kind: form.kind,
        isActive: form.is_active,
        startsAt: toIso(form.starts_at),
        endsAt: toIso(form.ends_at),
        severity: form.severity,
        targetVersion: form.target_version.trim() || null,
        minVersion: form.min_version.trim() || null,
        downloadUrl: form.download_url.trim() || null,
        platform: form.platform
      });
      editingId = null;
      form = emptyForm();
      notices = await invoke('list_announcements');
      await loadAnnouncements();
      await checkForUpdates().catch(() => {});
      info = 'Объявление сохранено';
    } catch (e) {
      error = humanError(e);
    } finally {
      busy = false;
    }
  }

  async function toggleNotice(item) {
    error = null;
    info = null;
    try {
      await invoke('save_announcement', {
        id: item.id,
        title: item.title,
        body: item.body,
        kind: item.kind,
        isActive: !item.is_active,
        startsAt: item.starts_at,
        endsAt: item.ends_at,
        severity: item.severity ?? 'news',
        targetVersion: item.target_version,
        minVersion: item.min_version,
        downloadUrl: item.download_url,
        platform: item.platform ?? 'all'
      });
      notices = await invoke('list_announcements');
      await loadAnnouncements();
      info = item.is_active ? 'Объявление выключено' : 'Объявление включено';
    } catch (e) {
      error = humanError(e);
    }
  }

  async function removeNotice(item) {
    if (!confirm(`Удалить объявление «${item.title}»?`)) return;
    error = null;
    info = null;
    try {
      await invoke('delete_announcement', { id: item.id });
      if (editingId === item.id) {
        editingId = null;
        form = emptyForm();
      }
      notices = await invoke('list_announcements');
      await loadAnnouncements();
      info = 'Объявление удалено';
    } catch (e) {
      error = humanError(e);
    }
  }

  async function killSwitch() {
    if (!canModerate) return;
    if (
      !confirm(
        'Kill switch включит критическое обновление для всех клиентов. Продолжить?'
      )
    ) {
      return;
    }
    busy = true;
    error = null;
    info = null;
    try {
      const result = await invoke('admin_kill_switch', { version: null });
      notices = await invoke('list_announcements');
      await loadAnnouncements();
      await checkForUpdates().catch(() => {});
      info = `Kill switch включён. Минимальная версия: ${result?.min_version ?? '—'}`;
    } catch (e) {
      error = humanError(e);
    } finally {
      busy = false;
    }
  }

  async function updateTier(user, tier) {
    error = null;
    info = null;
    try {
      const updated = await invoke('admin_update_user', {
        id: user.id,
        tier,
        role: null
      });
      users = users.map((item) => (item.id === updated.id ? updated : item));
      info = `Уровень @${updated.username ?? user.id}: ${TIER_LABEL[updated.tier] ?? updated.tier}`;
    } catch (e) {
      error = humanError(e);
      await refreshUsers();
    }
  }

  async function updateRole(user, role) {
    if (user.id === $profile?.id) {
      error = 'Свою роль менять нельзя: попросите другого администратора';
      return;
    }
    error = null;
    info = null;
    try {
      const updated = await invoke('admin_update_user', {
        id: user.id,
        tier: null,
        role
      });
      users = users.map((item) => (item.id === updated.id ? updated : item));
      info = `@${updated.username ?? user.id}: роль ${ROLE_LABEL[role] ?? role}`;
    } catch (e) {
      error = humanError(e);
      await refreshUsers();
    }
  }

  async function refreshUsers() {
    try {
      users = await invoke('admin_list_users');
    } catch {
      // Если список тоже недоступен, оставляем текущее состояние.
    }
  }

  async function setBan(user, banned) {
    if (!canModerateUser(user)) {
      error = 'Недостаточно прав для этого пользователя';
      return;
    }
    let reason = null;
    if (banned) {
      reason = prompt(`Причина бана @${user.username ?? user.id}:`, user.ban_reason ?? '');
      if (reason === null) return;
    }
    busy = true;
    error = null;
    info = null;
    try {
      const updated = await invoke('admin_set_ban', {
        id: user.id,
        banned,
        reason
      });
      users = users.map((item) => (item.id === updated.id ? updated : item));
      info = banned ? 'Пользователь забанен' : 'Пользователь разбанен';
    } catch (e) {
      error = humanError(e);
    } finally {
      busy = false;
    }
  }

  async function setMute(user, minutes) {
    if (!canModerateUser(user)) {
      error = 'Недостаточно прав для этого пользователя';
      return;
    }
    let reason = null;
    if (minutes !== 0) {
      reason = prompt(`Причина мута @${user.username ?? user.id}:`, user.mute_reason ?? '');
      if (reason === null) return;
    }
    busy = true;
    error = null;
    info = null;
    try {
      const updated = await invoke('admin_set_mute', {
        id: user.id,
        minutes,
        reason
      });
      users = users.map((item) => (item.id === updated.id ? updated : item));
      info =
        minutes === 0
          ? 'Мут снят'
          : minutes < 0
            ? 'Выдан бессрочный мут'
            : `Выдан мут на ${minutes === 60 ? '1 час' : '24 часа'}`;
    } catch (e) {
      error = humanError(e);
    } finally {
      busy = false;
    }
  }

  async function loadSettings() {
    settingsBusy = true;
    try {
      const stored = (await invoke('admin_settings')) ?? {};
      settings = {
        features: { calls: false, file_uploads: true, registration: true, ...(stored.features ?? {}) },
        limits: { max_file_mb: 25, messages_per_minute: 30, ...(stored.limits ?? {}) },
        maintenance: { enabled: false, message: '', ...(stored.maintenance ?? {}) },
        stop_words: { words: [], ...(stored.stop_words ?? {}) },
        updates: { min_version: '0.0.0', download_url: '', ...(stored.updates ?? {}) }
      };
      stopWordsText = (settings.stop_words.words ?? []).join(', ');
    } catch (e) {
      error = humanError(e);
    } finally {
      settingsBusy = false;
    }
  }

  async function saveSetting(key) {
    settingsBusy = true;
    error = null;
    info = null;
    try {
      let value;
      if (key === 'features') {
        value = {
          calls: Boolean(settings.features?.calls),
          file_uploads: Boolean(settings.features?.file_uploads),
          registration: Boolean(settings.features?.registration)
        };
      } else if (key === 'limits') {
        value = {
          max_file_mb: Number(settings.limits?.max_file_mb) || 0,
          messages_per_minute: Number(settings.limits?.messages_per_minute) || 0
        };
      } else if (key === 'maintenance') {
        value = {
          enabled: Boolean(settings.maintenance?.enabled),
          message: settings.maintenance?.message ?? ''
        };
      } else if (key === 'stop_words') {
        value = {
          words: stopWordsText
            .split(/[\n,]+/)
            .map((word) => word.trim())
            .filter(Boolean)
        };
      } else if (key === 'updates') {
        value = {
          min_version: settings.updates?.min_version?.trim() || '0.0.0',
          download_url:
            settings.updates?.download_url?.trim() ||
            'https://cipher-talk-site.vercel.app/download/'
        };
      }

      const saved = await invoke('admin_set_setting', { key, value });
      settings = { ...settings, [key]: saved };
      if (key === 'stop_words') stopWordsText = (saved?.words ?? []).join(', ');
      await checkForUpdates().catch(() => {});
      info = 'Настройка сохранена';
    } catch (e) {
      error = humanError(e);
    } finally {
      settingsBusy = false;
    }
  }

  function toIso(value) {
    if (!value) return null;
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? null : date.toISOString();
  }

  $: activeReports = reports.filter((item) =>
    ['open', 'reviewing'].includes(item.status)
  );

  $: canReviewReports = actorRank >= 2;

  $: visibleReports = reports.filter((item) => {
    if (reportFilter === 'all') return true;
    if (reportFilter === 'active') return ['open', 'reviewing'].includes(item.status);
    return item.status === reportFilter;
  });

  $: filteredUsers = userSearch.trim()
    ? users.filter((user) => {
        const needle = userSearch.trim().toLowerCase();
        return (
          (user.username ?? '').toLowerCase().includes(needle) ||
          (user.display_name ?? '').toLowerCase().includes(needle) ||
          user.id.toLowerCase().includes(needle)
        );
      })
    : users;

  async function setReportStatus(item, status, note = null) {
    busy = true;
    error = null;
    info = null;

    try {
      const resolution = (note ?? reportNotes[item.id] ?? '').trim();
      await invoke('update_report', {
        id: item.id,
        status,
        resolution: resolution || null
      });
      reports = await invoke('list_reports');
      info = `Жалоба на @${item.reported?.username ?? item.reported_id}: ${
        REPORT_STATUS_LABEL[status] ?? status
      }`;
    } catch (e) {
      error = humanError(e);
    } finally {
      busy = false;
    }
  }

  async function sanction(report, kind) {
    if (!canModerate) return;
    const label = kind === 'ban' ? 'забанить' : 'выдать мут на 24 часа';
    const reason = prompt(`Причина, чтобы ${label} @${reportTarget(report)}:`);
    if (reason === null) return;

    busy = true;
    error = null;
    info = null;
    try {
      if (kind === 'ban') {
        await invoke('admin_set_ban', {
          id: report.reported_id,
          banned: true,
          reason
        });
      } else {
        await invoke('admin_set_mute', {
          id: report.reported_id,
          minutes: 1440,
          reason
        });
      }

      await invoke('update_report', {
        id: report.id,
        status: 'resolved',
        resolution: reason
          ? `${kind === 'ban' ? 'Бан' : 'Мут 24 ч'}: ${reason}`
          : kind === 'ban'
            ? 'Бан'
            : 'Мут 24 ч'
      });
      reports = await invoke('list_reports');
      users = await invoke('admin_list_users');
      info = kind === 'ban' ? 'Пользователь забанен, жалоба решена' : 'Выдан мут, жалоба решена';
    } catch (e) {
      error = humanError(e);
    } finally {
      busy = false;
    }
  }

  function reportTarget(report) {
    return report.reported?.display_name ?? report.reported?.username ?? report.reported_id.slice(0, 8);
  }

  function reportAuthor(report) {
    return report.reporter?.display_name ?? report.reporter?.username ?? report.reporter_id.slice(0, 8);
  }

  function toLocalInput(iso) {
    if (!iso) return '';
    const date = new Date(iso);
    if (Number.isNaN(date.getTime())) return '';
    const pad = (n) => String(n).padStart(2, '0');
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(
      date.getHours()
    )}:${pad(date.getMinutes())}`;
  }

  function formatDate(value) {
    if (!value) return '';
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) return '';
    return date.toLocaleString('ru-RU', {
      day: '2-digit',
      month: 'short',
      hour: '2-digit',
      minute: '2-digit'
    });
  }

  function auditMeta(entry) {
    const meta = entry.metadata ?? {};
    return Object.entries(meta)
      .filter(([, value]) => value !== null && value !== undefined && value !== '')
      .map(([key, value]) =>
        `${key}: ${typeof value === 'object' ? JSON.stringify(value) : value}`
      )
      .join(' · ');
  }

  function shortId(id) {
    return id ? id.slice(0, 8) : '';
  }
</script>

<!-- svelte-ignore a11y-no-static-element-interactions a11y-click-events-have-key-events -->
<div class="modal-backdrop" role="presentation" on:click|self={() => dispatch('close')}>
  <div class="modal admin-modal">
    <div class="settings-head">
      <div>
        <h2>Администрирование</h2>
        <p class="admin-sub">Обновления, пользователи, жалобы и настройки</p>
      </div>
      <button class="icon-btn" on:click={() => dispatch('close')} aria-label="Закрыть">
        <Icon name="close" size={17} />
      </button>
    </div>

    <div class="admin-tabs">
      <button class:active={tab === 'overview'} on:click={() => switchTab('overview')}>
        <Icon name="info" size={15} />
        Обзор
      </button>
      <button class:active={tab === 'announcements'} on:click={() => switchTab('announcements')}>
        <Icon name="message" size={15} />
        Объявления
      </button>
      <button class:active={tab === 'users'} on:click={() => switchTab('users')}>
        <Icon name="user" size={15} />
        Пользователи
      </button>
      <button class:active={tab === 'reports'} on:click={() => switchTab('reports')}>
        <Icon name="alert" size={15} />
        Жалобы
        {#if activeReports.length > 0}
          <span class="tab-badge">{activeReports.length}</span>
        {/if}
      </button>
      {#if canSettings}
        <button class:active={tab === 'settings'} on:click={() => switchTab('settings')}>
          <Icon name="settings" size={15} />
          Настройки
        </button>
      {/if}
      <button class:active={tab === 'audit'} on:click={() => switchTab('audit')}>
        <Icon name="shield" size={15} />
        Аудит
      </button>
    </div>

    {#if error}<p class="form-error">{error}</p>{/if}
    {#if info}<p class="form-info">{info}</p>{/if}

    {#if loading}
      <div class="admin-loading"><div class="spinner"></div></div>
    {:else if tab === 'overview'}
      <div class="metric-grid">
        <div class="metric-card">
          <span>Пользователи</span>
          <strong>{metrics?.users ?? 0}</strong>
        </div>
        <div class="metric-card">
          <span>Активные сессии</span>
          <strong>{metrics?.active_sessions ?? 0}</strong>
        </div>
        <div class="metric-card">
          <span>Сообщения за 24 ч</span>
          <strong>{metrics?.messages_24h ?? 0}</strong>
        </div>
        <div class="metric-card">
          <span>Новые за 24 ч</span>
          <strong>{metrics?.new_users_24h ?? 0}</strong>
        </div>
        <div class="metric-card">
          <span>Открытые жалобы</span>
          <strong>{metrics?.open_reports ?? 0}</strong>
        </div>
        <div class="metric-card">
          <span>Администрация</span>
          <strong>{metrics?.staff ?? 0}</strong>
        </div>
      </div>

      <div class="notice" style="margin-top:16px">
        <Icon name="shield" size={17} />
        <p>
          Доступ проверяется на сервере по иерархии ролей: ГА, ЗГА, старший админ,
          админ и модератор. Объявления пишут роли от администратора и выше,
          настройки меняют только ГА и ЗГА, журнал аудита неизменяем.
        </p>
      </div>

      {#if metrics?.activity?.length}
        <section class="admin-list" style="margin-top:16px">
          <h3>Активность за 24 часа</h3>
          <div class="activity-bars">
            {#each metrics.activity as point}
              {@const max = Math.max(...metrics.activity.map((item) => item.count), 1)}
              <div class="activity-bar" title={`${formatDate(point.hour)} · ${point.count}`}>
                <span style={`height:${Math.max(4, (point.count / max) * 100)}%`}></span>
              </div>
            {/each}
          </div>
        </section>
      {/if}

    {:else if tab === 'announcements'}
      <div class="admin-split">
        <section class="admin-form">
          <h3>{editingId ? 'Редактировать объявление' : 'Новое объявление'}</h3>

          <div class="field">
            <label for="notice-title">Заголовок</label>
            <input id="notice-title" bind:value={form.title} maxlength="160" disabled={busy} />
          </div>

          <div class="field">
            <label for="notice-body">Текст</label>
            <textarea id="notice-body" bind:value={form.body} rows="4" maxlength="8000" disabled={busy}></textarea>
          </div>

          <div class="admin-row">
            <div class="field">
              <span class="field-label">Тип</span>
              <select
                bind:value={form.severity}
                on:change={onSeverityChange}
                disabled={busy}
              >
                {#each SEVERITIES as item}
                  <option value={item.value}>{item.label}</option>
                {/each}
              </select>
            </div>

            <div class="field">
              <span class="field-label">Платформа</span>
              <select bind:value={form.platform} disabled={busy}>
                {#each PLATFORMS as item}
                  <option value={item.value}>{item.label}</option>
                {/each}
              </select>
            </div>
          </div>

          {#if form.severity !== 'news'}
            <div class="admin-row">
              <div class="field">
                <label for="notice-target">Версия для установки</label>
                <input
                  id="notice-target"
                  bind:value={form.target_version}
                  placeholder="1.0.2"
                  disabled={busy}
                />
              </div>
              <div class="field">
                <label for="notice-min">Минимальная версия</label>
                <input
                  id="notice-min"
                  bind:value={form.min_version}
                  placeholder="1.0.2"
                  disabled={busy}
                />
              </div>
            </div>

            <div class="field">
              <label for="notice-download">Ссылка на загрузку</label>
              <input
                id="notice-download"
                bind:value={form.download_url}
                placeholder="https://cipher-talk-site.vercel.app/download/"
                disabled={busy}
              />
            </div>
          {/if}

          <div class="admin-row">
            <div class="field">
              <label for="notice-start">Начало</label>
              <input id="notice-start" type="datetime-local" bind:value={form.starts_at} disabled={busy} />
            </div>
            <div class="field">
              <label for="notice-end">Конец (необязательно)</label>
              <input id="notice-end" type="datetime-local" bind:value={form.ends_at} disabled={busy} />
            </div>
          </div>

          <label class="switch-field">
            <input type="checkbox" bind:checked={form.is_active} disabled={busy} />
            <span>Активно</span>
          </label>

          <div class="admin-form-actions">
            {#if editingId}
              <button class="btn btn-ghost" on:click={startCreate} disabled={busy}>Отмена</button>
            {/if}
            <button class="btn btn-primary" on:click={saveNotice} disabled={busy}>
              {busy ? 'Сохраняем…' : editingId ? 'Сохранить' : 'Опубликовать'}
            </button>
          </div>

          {#if canModerate}
            <div class="kill-switch">
              <div>
                <strong>Kill switch</strong>
                <p>Срочно включает критическое обновление для всех клиентов.</p>
              </div>
              <button class="btn btn-danger btn-sm" on:click={killSwitch} disabled={busy}>
                Включить
              </button>
            </div>
          {/if}
        </section>

        <section class="admin-list">
          <h3>Все объявления ({notices.length})</h3>

          {#if notices.length === 0}
            <p class="settings-hint">Пока нет ни одного объявления.</p>
          {:else}
            {#each notices as item (item.id)}
              <div class="admin-notice" class:inactive={!item.is_active}>
                <div class="admin-notice-head">
                  <span
                    class="tag"
                    class:tag-accent={item.severity === 'soft'}
                    class:tag-incident={item.severity === 'critical'}
                  >
                    {SEVERITIES.find((s) => s.value === item.severity)?.label ?? item.kind}
                  </span>
                  <strong>{item.title}</strong>
                </div>
                <p>{item.body}</p>
                {#if item.target_version}
                  <p class="update-time">
                    Версия {item.target_version}
                    {#if item.min_version} · минимум {item.min_version}{/if}
                    {#if item.platform && item.platform !== 'all'} · {item.platform}{/if}
                  </p>
                {/if}
                <div class="admin-notice-foot">
                  <span class="update-time">
                    {formatDate(item.starts_at)}{#if item.ends_at} — {formatDate(item.ends_at)}{/if}
                  </span>
                  <div class="admin-notice-actions">
                    <button class="mini-btn" on:click={() => toggleNotice(item)}>
                      {item.is_active ? 'Выключить' : 'Включить'}
                    </button>
                    <button class="mini-btn" on:click={() => startEdit(item)}>Изменить</button>
                    <button class="mini-btn danger" on:click={() => removeNotice(item)}>Удалить</button>
                  </div>
                </div>
              </div>
            {/each}
          {/if}
        </section>
      </div>

    {:else if tab === 'reports'}
      <section class="admin-list">
        <div class="reports-head">
          <h3>Жалобы ({activeReports.length} активных)</h3>
          <div class="segmented reports-filter">
            {#each REPORT_FILTERS as filter}
              <button
                class="segment"
                class:active={reportFilter === filter.value}
                on:click={() => (reportFilter = filter.value)}
              >
                {filter.label}
              </button>
            {/each}
          </div>
        </div>

        {#if visibleReports.length === 0}
          <p class="settings-hint">В этой категории жалоб нет.</p>
        {:else}
          {#each visibleReports as report (report.id)}
            <div class="admin-notice report-card">
              <div class="admin-notice-head">
                <span class="tag tag-{report.status === 'open' ? 'incident' : 'info'}">
                  {REPORT_STATUS_LABEL[report.status] ?? report.status}
                </span>
                <strong>
                  {REPORT_REASON_LABEL[report.reason] ?? report.reason}
                </strong>
              </div>

              <p>
                <strong>@{reportTarget(report)}</strong>
                — жалуется <strong>@{reportAuthor(report)}</strong>
              </p>

              {#if report.details}
                <p class="report-details">{report.details}</p>
              {/if}

              {#if report.resolution}
                <p class="report-details"><em>Решение:</em> {report.resolution}</p>
              {/if}

              <div class="report-meta">
                <span class="update-time">{formatDate(report.created_at)}</span>
                {#if report.reviewed_at}
                  <span class="update-time">Проверено: {formatDate(report.reviewed_at)}</span>
                {/if}
              </div>

              {#if !canReviewReports}
                <p class="settings-hint">Только просмотр: разбирать жалобы может администратор.</p>
              {:else if ['open', 'reviewing'].includes(report.status)}
                <div class="field report-note">
                  <label for={`report-note-${report.id}`}>Комментарий проверяющего</label>
                  <input
                    id={`report-note-${report.id}`}
                    bind:value={reportNotes[report.id]}
                    maxlength="2000"
                    placeholder="Что сделано по жалобе"
                    disabled={busy}
                  />
                </div>

                <div class="admin-notice-actions">
                  <button
                    class="mini-btn danger"
                    on:click={() => sanction(report, 'ban')}
                    disabled={busy}
                  >
                    Забанить
                  </button>
                  <button
                    class="mini-btn"
                    on:click={() => sanction(report, 'mute')}
                    disabled={busy}
                  >
                    Выдать мут
                  </button>
                  <button
                    class="mini-btn"
                    on:click={() => setReportStatus(report, 'dismissed')}
                    disabled={busy}
                  >
                    Отклонить
                  </button>
                  {#if report.status === 'open'}
                    <button
                      class="mini-btn"
                      on:click={() => setReportStatus(report, 'reviewing')}
                      disabled={busy}
                    >
                      Взять в работу
                    </button>
                  {/if}
                  <button
                    class="mini-btn"
                    on:click={() => setReportStatus(report, 'resolved')}
                    disabled={busy}
                  >
                    Решена
                  </button>
                </div>
              {:else}
                <div class="admin-notice-actions">
                  <button
                    class="mini-btn"
                    on:click={() => setReportStatus(report, 'open')}
                    disabled={busy}
                  >
                    Вернуть в работу
                  </button>
                </div>
              {/if}
            </div>
          {/each}
        {/if}
      </section>

    {:else if tab === 'settings'}
      {#if !canSettings}
        <p class="settings-hint">Системные настройки доступны только ГА и ЗГА.</p>
      {:else if settingsBusy && !settings}
        <div class="admin-loading"><div class="spinner"></div></div>
      {:else if settings}
        <div class="settings-grid">
          <section class="settings-section">
            <h3>Функции</h3>
            <label class="switch-row">
              <span>
                <strong>Звонки</strong>
                <small>Разрешить аудио- и видеозвонки</small>
              </span>
              <input type="checkbox" bind:checked={settings.features.calls} />
            </label>
            <label class="switch-row">
              <span>
                <strong>Загрузка файлов</strong>
                <small>Вложения в сообщениях</small>
              </span>
              <input type="checkbox" bind:checked={settings.features.file_uploads} />
            </label>
            <label class="switch-row">
              <span>
                <strong>Регистрация</strong>
                <small>Открыта для новых пользователей</small>
              </span>
              <input type="checkbox" bind:checked={settings.features.registration} />
            </label>
            <button class="btn btn-primary btn-sm" on:click={() => saveSetting('features')} disabled={settingsBusy}>
              Сохранить
            </button>
          </section>

          <section class="settings-section">
            <h3>Лимиты</h3>
            <div class="field">
              <label for="limit-file">Максимальный размер файла, МБ</label>
              <input id="limit-file" type="number" min="1" bind:value={settings.limits.max_file_mb} />
            </div>
            <div class="field">
              <label for="limit-rate">Сообщений в минуту</label>
              <input id="limit-rate" type="number" min="0" bind:value={settings.limits.messages_per_minute} />
            </div>
            <button class="btn btn-primary btn-sm" on:click={() => saveSetting('limits')} disabled={settingsBusy}>
              Сохранить
            </button>
          </section>

          <section class="settings-section">
            <h3>Тех. работы</h3>
            <label class="switch-row">
              <span>
                <strong>Режим тех. работ</strong>
                <small>Показать баннер всем клиентам</small>
              </span>
              <input type="checkbox" bind:checked={settings.maintenance.enabled} />
            </label>
            <div class="field">
              <label for="maintenance-message">Сообщение</label>
              <textarea id="maintenance-message" rows="2" bind:value={settings.maintenance.message}></textarea>
            </div>
            <button class="btn btn-primary btn-sm" on:click={() => saveSetting('maintenance')} disabled={settingsBusy}>
              Сохранить
            </button>
          </section>

          <section class="settings-section">
            <h3>Стоп-слова</h3>
            <p class="settings-hint">Через запятую или с новой строки. Сообщения с ними отклоняются.</p>
            <textarea rows="5" bind:value={stopWordsText}></textarea>
            <button class="btn btn-primary btn-sm" on:click={() => saveSetting('stop_words')} disabled={settingsBusy}>
              Сохранить
            </button>
          </section>

          <section class="settings-section">
            <h3>Обновления</h3>
            <div class="field">
              <label for="update-min">Минимальная версия</label>
              <input id="update-min" bind:value={settings.updates.min_version} placeholder="0.0.0" />
            </div>
            <div class="field">
              <label for="update-url">Ссылка на загрузку</label>
              <input id="update-url" bind:value={settings.updates.download_url} />
            </div>
            <button class="btn btn-primary btn-sm" on:click={() => saveSetting('updates')} disabled={settingsBusy}>
              Сохранить
            </button>
          </section>
        </div>
      {/if}

    {:else if tab === 'audit'}
      <section class="admin-list">
        <h3>Журнал действий ({auditLogs.length})</h3>
        {#if auditLogs.length === 0}
          <p class="settings-hint">Записей пока нет.</p>
        {:else}
          <div class="audit-list">
            {#each auditLogs as entry (entry.id)}
              <div class="audit-row">
                <span class="audit-time">{formatDate(entry.created_at)}</span>
                <span class="audit-action">{ACTION_LABEL[entry.action_type] ?? entry.action_type}</span>
                <span class="audit-admin">{entry.admin_id ? shortId(entry.admin_id) : 'система'}</span>
                <span class="audit-target">
                  {entry.target_user ? shortId(entry.target_user) : entry.target_id ?? '—'}
                </span>
                <span class="audit-meta">{auditMeta(entry)}</span>
              </div>
            {/each}
          </div>
        {/if}
      </section>

    {:else}
      <section class="admin-list">
        <div class="reports-head">
          <h3>Пользователи ({filteredUsers.length})</h3>
          <input
            class="search-input admin-user-search"
            bind:value={userSearch}
            placeholder="Поиск по имени, username или ID"
          />
        </div>
        <div class="admin-users">
          {#each filteredUsers as user (user.id)}
            <div class="admin-user">
              <span class="avatar avatar-sm">
                {(user.display_name || user.username || '?').replace(/^@/, '').slice(0, 1).toUpperCase()}
              </span>
              <div class="admin-user-body">
                <strong>{user.display_name || `@${user.username ?? 'без имени'}`}</strong>
                <span>
                  @{user.username ?? '—'} · id {shortId(user.id)} · рег. {formatDate(user.created_at)}
                </span>
                <span class="admin-user-extra">
                  IP {user.last_ip || '—'} · клиент {user.last_client_version || '—'}
                  {#if user.is_banned}<em class="danger-text"> · забанен</em>{/if}
                  {#if isMuted(user)}<em class="warn-text"> · мут до {formatDate(user.muted_until)}</em>{/if}
                </span>
              </div>
              <select
                class="tier-select"
                value={roleOf(user)}
                on:change={(event) => updateRole(user, event.currentTarget.value)}
                disabled={!canChangeRole(user)}
                title={user.id === $profile?.id ? 'Свою роль менять нельзя' : 'Роль'}
              >
                {#each ROLES as role}
                  <option value={role}>{ROLE_LABEL[role]}</option>
                {/each}
              </select>
              <select
                class="tier-select"
                value={user.tier ?? 'free'}
                on:change={(event) => updateTier(user, event.currentTarget.value)}
                disabled={!canChangeTier(user)}
                title={user.id === $profile?.id ? 'Свой уровень может менять только ГА' : 'Уровень'}
              >
                {#each TIERS as tier}
                  <option value={tier}>{TIER_LABEL[tier]}</option>
                {/each}
              </select>
              <div class="admin-user-actions">
                <button
                  class="mini-btn"
                  class:danger={!user.is_banned}
                  on:click={() => setBan(user, !user.is_banned)}
                  disabled={busy || !canModerateUser(user)}
                >
                  {user.is_banned ? 'Разбанить' : 'Забанить'}
                </button>
                <select
                  class="tier-select mute-select"
                  value={isMuted(user) ? 'current' : '0'}
                  on:change={(event) => {
                    const value = Number(event.currentTarget.value);
                    if (Number.isFinite(value)) setMute(user, value);
                  }}
                  disabled={busy || !canModerateUser(user)}
                  title="Мут"
                >
                  <option value="current" disabled>{isMuted(user) ? 'Мут активен' : 'Мут'}</option>
                  <option value="0">Снять мут</option>
                  <option value="60">1 час</option>
                  <option value="1440">24 часа</option>
                  <option value="-1">Навсегда</option>
                </select>
              </div>
            </div>
          {/each}
        </div>
      </section>
    {/if}
  </div>
</div>
