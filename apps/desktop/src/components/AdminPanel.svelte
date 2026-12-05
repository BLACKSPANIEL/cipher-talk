<script>
  // Панель администрирования: обзор, объявления, пользователи.
  //
  // Все операции идут через Tauri-команды, а реальные права проверяет
  // PostgreSQL через RLS (profiles.is_admin). Фронтенд лишь скрывает UI.
  import { createEventDispatcher, onMount } from 'svelte';
  import { invoke } from '@tauri-apps/api/core';
  import { profile } from '../stores/auth.js';
  import { loadAnnouncements } from '../stores/announcements.js';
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
  const TIER_LABEL = { free: 'Бесплатный', plus: 'Плюс', elite: 'Элита' };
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

  function roleRank(role) {
    return ROLE_RANK[role] ?? 0;
  }

  function roleOf(user) {
    return user.role ?? (user.is_admin ? 'admin' : 'user');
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
      const [m, n, u] = await Promise.all([
        invoke('admin_metrics'),
        invoke('list_announcements'),
        invoke('admin_list_users')
      ]);
      metrics = m;
      notices = n ?? [];
      users = u ?? [];
    } catch (e) {
      error = String(e);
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
    } catch (e) {
      error = String(e);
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
      error = String(e);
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
      error = String(e);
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
      error = String(e);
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
      info = `Тариф @${updated.username ?? user.id}: ${TIER_LABEL[updated.tier] ?? updated.tier}`;
    } catch (e) {
      error = String(e);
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
      error = String(e);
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
    {:else}
      <section class="admin-list">
        <h3>Пользователи ({users.length})</h3>
        <div class="admin-users">
          {#each users as user (user.id)}
            <div class="admin-user">
              <span class="avatar avatar-sm">{(user.username ?? '?').slice(0, 1).toUpperCase()}</span>
              <div class="admin-user-body">
                <strong>@{user.username ?? 'без имени'}</strong>
                <span>{user.status ?? '—'} · id {shortId(user.id)}</span>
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
                title={user.id === $profile?.id ? 'Свой тариф может менять только ГА' : 'Тариф'}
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
