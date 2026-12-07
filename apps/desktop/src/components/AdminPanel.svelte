<script>
  // Панель администрирования: обзор, объявления, пользователи.
  //
  // Все операции идут через Tauri-команды, а реальные права проверяет
  // PostgreSQL через RLS (profiles.is_admin). Фронтенд лишь скрывает UI.
  import { createEventDispatcher, onMount } from 'svelte';
  import { invoke } from '@tauri-apps/api/core';
  import { profile } from '../stores/auth.js';
  import { loadAnnouncements } from '../stores/announcements.js';
  import { humanError } from '../lib/errors.js';
  import Icon from './Icon.svelte';

  const dispatch = createEventDispatcher();

  const KINDS = [
    { value: 'info', label: 'Новость' },
    { value: 'update', label: 'Обновление' },
    { value: 'maintenance', label: 'Тех. работы' },
    { value: 'incident', label: 'Инцидент' }
  ];
  const KIND_LABEL = Object.fromEntries(KINDS.map((item) => [item.value, item.label]));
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

  function roleRank(role) {
    return ROLE_RANK[role] ?? 0;
  }

  function roleOf(user) {
    return user.role ?? (user.is_admin ? 'admin' : 'user');
  }

  function presence(user) {
    if (user.status === 'away') return 'Отошёл';
    if (user.status === 'offline') return 'Не в сети';
    const seen = user.last_seen_at ? Date.parse(user.last_seen_at) : 0;
    if (!seen) return user.status === 'online' ? 'В сети' : 'Не в сети';
    return Date.now() - seen < 2 * 60 * 1000 ? 'В сети' : 'Не в сети';
  }

  function canChangeRole(user) {
    if (user.id === $profile?.id) return false;
    const actor = roleRank($profile?.role ?? ($profile?.is_admin ? 'admin' : 'user'));
    return actor >= 5 || roleRank(roleOf(user)) < actor;
  }

  // Свой тариф может менять только ГА; остальным себе тариф недоступен.
  function canChangeTier(user) {
    const actor = roleRank($profile?.role ?? ($profile?.is_admin ? 'admin' : 'user'));
    if (user.id === $profile?.id) return actor >= 5;
    return actor >= 5 || roleRank(roleOf(user)) < actor;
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

  let editingId = null;
  let form = emptyForm();

  function emptyForm() {
    return { title: '', body: '', kind: 'info', is_active: true, starts_at: '', ends_at: '' };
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
      is_active: item.is_active,
      starts_at: toLocalInput(item.starts_at),
      ends_at: toLocalInput(item.ends_at)
    };
    info = null;
    error = null;
  }

  async function saveNotice() {
    if (!form.title.trim() || !form.body.trim()) {
      error = 'Заполните заголовок и текст объявления';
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
        endsAt: toIso(form.ends_at)
      });
      editingId = null;
      form = emptyForm();
      notices = await invoke('list_announcements');
      await loadAnnouncements();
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
        endsAt: item.ends_at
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
      try {
        users = await invoke('admin_list_users');
      } catch {
        // Если список тоже недоступен, оставляем текущее состояние.
      }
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
      try {
        users = await invoke('admin_list_users');
      } catch {
        // Если список тоже недоступен, оставляем текущее состояние.
      }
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

  $: canReviewReports =
    roleRank($profile?.role ?? ($profile?.is_admin ? 'admin' : 'user')) >= 2;

  $: visibleReports = reports.filter((item) => {
    if (reportFilter === 'all') return true;
    if (reportFilter === 'active') return ['open', 'reviewing'].includes(item.status);
    return item.status === reportFilter;
  });

  async function setReportStatus(item, status) {
    busy = true;
    error = null;
    info = null;

    try {
      const note = (reportNotes[item.id] ?? '').trim();
      await invoke('update_report', {
        id: item.id,
        status,
        resolution: note || null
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

  function reportTarget(report) {
    return report.reported?.username ?? report.reported_id.slice(0, 8);
  }

  function reportAuthor(report) {
    return report.reporter?.username ?? report.reporter_id.slice(0, 8);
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
        <p class="admin-sub">Объявления, пользователи и сводка</p>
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
          <span>Чаты</span>
          <strong>{metrics?.conversations ?? 0}</strong>
        </div>
        <div class="metric-card">
          <span>Сообщения</span>
          <strong>{metrics?.messages ?? 0}</strong>
        </div>
        <div class="metric-card">
          <span>Активные объявления</span>
          <strong>{metrics?.active_announcements ?? 0}</strong>
        </div>
      </div>

      <div class="notice" style="margin-top:16px">
        <Icon name="shield" size={17} />
        <p>
          Доступ проверяется на сервере по иерархии ролей: ГА, ЗГА, старший админ,
          админ и модератор. Писать объявления могут роли от администратора и выше,
          модератор видит панель только для чтения. Обычный клиент видит лишь
          активные объявления.
        </p>
      </div>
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
              <select bind:value={form.kind} disabled={busy}>
                {#each KINDS as kind}
                  <option value={kind.value}>{kind.label}</option>
                {/each}
              </select>
            </div>

            <label class="switch-field">
              <input type="checkbox" bind:checked={form.is_active} disabled={busy} />
              <span>Активно</span>
            </label>
          </div>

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

          <div class="admin-form-actions">
            {#if editingId}
              <button class="btn btn-ghost" on:click={startCreate} disabled={busy}>Отмена</button>
            {/if}
            <button class="btn btn-primary" on:click={saveNotice} disabled={busy}>
              {busy ? 'Сохраняем…' : editingId ? 'Сохранить' : 'Опубликовать'}
            </button>
          </div>
        </section>

        <section class="admin-list">
          <h3>Все объявления ({notices.length})</h3>

          {#if notices.length === 0}
            <p class="settings-hint">Пока нет ни одного объявления.</p>
          {:else}
            {#each notices as item (item.id)}
              <div class="admin-notice" class:inactive={!item.is_active}>
                <div class="admin-notice-head">
                  <span class="tag tag-{item.kind}">{KIND_LABEL[item.kind] ?? item.kind}</span>
                  <strong>{item.title}</strong>
                </div>
                <p>{item.body}</p>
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
                  <button
                    class="mini-btn danger"
                    on:click={() => setReportStatus(report, 'dismissed')}
                    disabled={busy}
                  >
                    Отклонить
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
    {:else}
      <section class="admin-list">
        <h3>Пользователи ({users.length})</h3>
        <div class="admin-users">
          {#each users as user (user.id)}
            <div class="admin-user">
              <span class="avatar avatar-sm">{(user.username ?? '?').slice(0, 1).toUpperCase()}</span>
              <div class="admin-user-body">
                <strong>@{user.username ?? 'без имени'}</strong>
                <span>{presence(user)} · id {shortId(user.id)}</span>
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
            </div>
          {/each}
        </div>
      </section>
    {/if}
  </div>
</div>
