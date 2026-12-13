<script>
  import { onMount } from 'svelte';
  import Icon from '../components/Icon.svelte';
  import Modal from '../components/Modal.svelte';
  import { humanError } from '../lib/errors.js';
  import { formatDateTime, shortId, userName } from '../lib/format.js';
  import { canActOn, roleLabel, statusLabel, TIER_LABEL } from '../lib/roles.js';
  import { rpc, select } from '../lib/supabase.js';
  import { askConfirm } from '../stores/confirm.js';
  import { capabilities, session } from '../stores/session.js';
  import { can, loadRoles, roles } from '../stores/roles.js';
  import { toastError, toastSuccess } from '../stores/toast.js';

  let users = [];
  let loading = true;
  let query = '';
  let action = null;
  let target = null;
  let reason = '';
  let muteMinutes = 1440;
  let saving = false;
  let assigningId = '';
  let formError = '';

  $: isOwner = Boolean(
    $capabilities?.is_owner ||
      $capabilities?.role === 'owner' ||
      ($capabilities?.weight ?? 0) >= 100
  );

  // Диагностика для расследования: действия владельца должны показывать
  // isOwner === true, role === 'owner' и заполненный массив ролей.
  $: console.log('[Users] isOwner / capabilities', isOwner, $capabilities);
  $: console.log('[Users] roles', $roles?.length ?? 0, $roles);

  const muteOptions = [
    { value: 60, label: '1 час' },
    { value: 1440, label: '24 часа' },
    { value: 10080, label: '7 дней' },
    { value: -1, label: 'Навсегда' },
    { value: 0, label: 'Снять мут' }
  ];

  const actionTitles = {
    ban: 'Заблокировать пользователя',
    unban: 'Разблокировать пользователя',
    mute: 'Выдать мут',
    warn: 'Выдать предупреждение'
  };

  onMount(() => {
    console.log('[Users] onMount capabilities/session', $capabilities, $session);
    loadUsers();
    loadRoles().then(() => console.log('[Users] roles after load', $roles));
  });

  async function loadUsers() {
    loading = true;
    try {
      const rows = await select(
        'profiles',
        'select=id,username,display_name,avatar_url,role,role_id,tier,is_banned,ban_reason,muted_until,created_at,last_seen_at&order=created_at.desc&limit=500'
      );
      users = Array.isArray(rows) ? rows : [];
    } catch (error) {
      toastError(humanError(error, 'Не удалось загрузить пользователей'));
    } finally {
      loading = false;
    }
  }

  // Права берутся из roles.permissions (RPC user_permissions), а не из
  // жёстко заданной роли. Вес всё равно проверяется сервером.
  function canModerate(user, capability) {
    return can(capability) &&
      canActOn($capabilities?.role, user.role, user.id, $session?.user?.id);
  }

  // Supabase отдаёт role строкой, но защищаемся от null/объекта из старых данных.
  function roleNameOf(user) {
    const value = user?.role;
    if (typeof value === 'string') return value;
    if (value && typeof value === 'object') return String(value.name ?? '');
    return '';
  }

  function currentRoleId(user) {
    const name = roleNameOf(user);
    return user.role_id || $roles.find((item) => item.name === name)?.id || '';
  }

  async function changeRole(user, roleId) {
    if (!roleId || roleId === currentRoleId(user)) return;
    assigningId = user.id;
    try {
      const result = await rpc('assign_user_role', {
        p_user_id: user.id,
        p_role_id: roleId
      });
      const updated = Array.isArray(result) ? result[0] : result;
      users = users.map((item) =>
        item.id === user.id
          ? {
              ...item,
              role: updated?.role || item.role,
              role_id: updated?.role_id || roleId
            }
          : item
      );
      toastSuccess('Роль пользователя обновлена');
    } catch (error) {
      const detail =
        error?.message ||
        error?.details ||
        error?.hint ||
        (typeof error === 'string' ? error : JSON.stringify(error));
      console.error('[Users] assign_user_role failed', error);
      toastError(`Не удалось изменить роль: ${detail}`);
      await loadUsers();
    } finally {
      assigningId = '';
    }
  }

  function blockedHint(user) {
    if (user.id === $session?.user?.id) return 'Нельзя действовать на свой аккаунт';
    if (roleNameOf(user) === 'owner') return 'Действия с владельцем запрещены';
    if (roleNameOf(user) === 'user') return 'Недостаточно прав';
    return 'Нельзя действовать на равного или старшего по весу';
  }

  function openAction(kind, user) {
    action = kind;
    target = user;
    formError = '';
    reason = '';
    muteMinutes = user.muted_until && new Date(user.muted_until).getTime() > Date.now() ? 1440 : 1440;
  }

  function closeAction() {
    if (saving) return;
    action = null;
    target = null;
    reason = '';
    formError = '';
  }

  async function submitAction() {
    if (!target || !action) return;
    formError = '';

    if (action === 'ban' && !reason.trim()) {
      formError = 'Укажите причину блокировки.';
      return;
    }
    if (action === 'mute' && Number(muteMinutes) !== 0 && !reason.trim()) {
      formError = 'Укажите причину мута.';
      return;
    }
    if (action === 'warn' && !reason.trim()) {
      formError = 'Укажите причину предупреждения.';
      return;
    }

    const name = userName(target);
    const confirmed = await askConfirm(
      action === 'ban'
        ? {
            title: 'Заблокировать аккаунт?',
            message: `${name} потеряет доступ к чатам. Причина: ${reason.trim()}`,
            confirmLabel: 'Заблокировать',
            danger: true
          }
        : action === 'unban'
          ? {
              title: 'Разблокировать аккаунт?',
              message: `${name} снова получит доступ к сервису.`,
              confirmLabel: 'Разблокировать',
              danger: false
            }
          : {
              title: action === 'mute' ? 'Применить мут?' : 'Выдать предупреждение?',
              message: `${name}: ${reason.trim() || 'без причины'}`,
              confirmLabel: 'Подтвердить',
              danger: action === 'mute'
            }
    );

    if (!confirmed) return;

    saving = true;
    try {
      if (action === 'ban') {
        await rpc('admin_set_ban', { p_user: target.id, p_banned: true, p_reason: reason.trim() });
        toastSuccess('Пользователь заблокирован');
      } else if (action === 'unban') {
        await rpc('admin_set_ban', { p_user: target.id, p_banned: false, p_reason: null });
        toastSuccess('Пользователь разблокирован');
      } else if (action === 'mute') {
        await rpc('admin_set_mute', {
          p_user: target.id,
          p_minutes: Number(muteMinutes),
          p_reason: reason.trim() || null
        });
        toastSuccess(Number(muteMinutes) === 0 ? 'Мут снят' : 'Мут применён');
      } else if (action === 'warn') {
        await rpc('admin_warn_user', { p_user: target.id, p_reason: reason.trim() });
        toastSuccess('Предупреждение выдано');
      }
      action = null;
      target = null;
      reason = '';
      await loadUsers();
    } catch (error) {
      formError = humanError(error, 'Не удалось выполнить действие');
      toastError(formError);
    } finally {
      saving = false;
    }
  }

  $: needle = query.trim().toLowerCase();
  $: filtered = needle
    ? users.filter((user) => {
        const haystack = `${user.username || ''} ${user.display_name || ''} ${user.id || ''}`.toLowerCase();
        return haystack.includes(needle);
      })
    : users;

  $: mutedCount = users.filter(
    (user) => user.muted_until && new Date(user.muted_until).getTime() > Date.now()
  ).length;
  $: bannedCount = users.filter((user) => user.is_banned).length;
</script>

<div class="toolbar">
  <div class="search-box">
    <Icon name="search" size={17} />
    <input bind:value={query} placeholder="Поиск по username, имени или ID" />
  </div>
  <div class="toolbar-meta">
    <span class="pill">{users.length} аккаунтов</span>
    <span class="pill pill-danger">{bannedCount} бан</span>
    <span class="pill pill-warn">{mutedCount} мут</span>
    <button class="icon-btn" type="button" title="Обновить" on:click={loadUsers} disabled={loading}>
      <Icon name="refresh" size={16} />
    </button>
  </div>
</div>

<section class="glass panel table-panel">
  {#if loading}
    <div class="empty">
      <span class="spinner"></span>
      <p>Загружаем пользователей…</p>
    </div>
  {:else if filtered.length === 0}
    <div class="empty">
      <Icon name="users" size={28} />
      <p>{query ? 'Ничего не найдено.' : 'Список пуст.'}</p>
    </div>
  {:else}
    <div class="table-wrap">
      <table class="data-table">
        <thead>
          <tr>
            <th>Пользователь</th>
            <th>Роль</th>
            <th>Статус</th>
            <th>Регистрация</th>
            <th>Был в сети</th>
            <th class="right">Действия</th>
          </tr>
        </thead>
        <tbody>
          {#each filtered as user (user.id)}
            <tr>
              <td>
                <div class="user-cell">
                  <span class="avatar">{(user.display_name || user.username || '?').slice(0, 1).toUpperCase()}</span>
                  <div>
                    <strong>{userName(user)}</strong>
                    <span>
                      @{user.username || shortId(user.id)}
                      <em class="tier">{TIER_LABEL[user.tier] || user.tier || 'free'}</em>
                    </span>
                  </div>
                </div>
              </td>
              <td>
                {#if isOwner && roleNameOf(user) !== 'owner' && user.id !== $session?.user?.id}
                  <select
                    class="role-select"
                    value={currentRoleId(user)}
                    disabled={assigningId === user.id || loading || !$roles.length}
                    aria-label={`Роль пользователя ${userName(user)}`}
                    on:change={(event) => changeRole(user, event.currentTarget.value)}
                  >
                    {#if !$roles.length}
                      <option value="">Роли не загружены</option>
                    {/if}
                    {#each $roles as role (role.id)}
                      <option value={role.id}>{role.name} · {role.weight}</option>
                    {/each}
                  </select>
                {:else}
                  <span class="role role-{roleNameOf(user)}">{roleLabel(roleNameOf(user))}</span>
                {/if}
              </td>
              <td>
                <span class="status status-{user.is_banned ? 'banned' : user.muted_until && new Date(user.muted_until).getTime() > Date.now() ? 'muted' : 'ok'}">
                  {statusLabel(user)}
                </span>
                {#if user.is_banned && user.ban_reason}
                  <p class="cell-note" title={user.ban_reason}>{user.ban_reason}</p>
                {:else if user.muted_until && new Date(user.muted_until).getTime() > Date.now()}
                  <p class="cell-note">до {formatDateTime(user.muted_until)}</p>
                {/if}
              </td>
              <td class="muted">{formatDateTime(user.created_at)}</td>
              <td class="muted">{formatDateTime(user.last_seen_at)}</td>
              <td>
                <div class="row-actions">
                  {#if user.is_banned}
                    <button
                      class="btn btn-ghost btn-xs"
                      type="button"
                      disabled={!canModerate(user, 'can_ban')}
                      title={canModerate(user, 'can_ban') ? 'Разблокировать' : blockedHint(user)}
                      on:click={() => openAction('unban', user)}
                    >Разбан</button>
                  {:else}
                    <button
                      class="btn btn-danger-ghost btn-xs"
                      type="button"
                      disabled={!canModerate(user, 'can_ban')}
                      title={canModerate(user, 'can_ban') ? 'Заблокировать' : blockedHint(user)}
                      on:click={() => openAction('ban', user)}
                    >Бан</button>
                  {/if}

                  <button
                    class="btn btn-ghost btn-xs"
                    type="button"
                    disabled={!canModerate(user, 'can_mute')}
                    title={canModerate(user, 'can_mute') ? 'Выдать мут' : blockedHint(user)}
                    on:click={() => openAction('mute', user)}
                  >Мут</button>

                  <button
                    class="btn btn-ghost btn-xs"
                    type="button"
                    disabled={!canModerate(user, 'can_mute')}
                    title={canModerate(user, 'can_mute') ? 'Выдать предупреждение' : blockedHint(user)}
                    on:click={() => openAction('warn', user)}
                  >Варн</button>
                </div>
              </td>
            </tr>
          {/each}
        </tbody>
      </table>
    </div>
  {/if}
</section>

{#if action && target}
  <Modal
    title={actionTitles[action]}
    subtitle={`${userName(target)} · @${target.username || shortId(target.id)}`}
    width="520px"
    onClose={closeAction}
  >
    {#if action === 'mute'}
      <label class="field">
        <span>Длительность</span>
        <select bind:value={muteMinutes} disabled={saving}>
          {#each muteOptions as option}
            <option value={option.value}>{option.label}</option>
          {/each}
        </select>
      </label>
    {/if}

    {#if action !== 'unban'}
      <label class="field">
        <span>Причина{action === 'warn' ? ' (обязательно)' : Number(muteMinutes) === 0 && action === 'mute' ? '' : ' (обязательно)'}</span>
        <textarea
          rows="4"
          bind:value={reason}
          placeholder="Кратко опишите нарушение или решение"
          disabled={saving}
        ></textarea>
      </label>
    {:else}
      <p class="hint-box">
        Аккаунт будет разблокирован. Причина не требуется, действие попадёт в журнал аудита.
      </p>
    {/if}

    {#if formError}
      <div class="form-error">
        <Icon name="alert" size={16} />
        <span>{formError}</span>
      </div>
    {/if}

    <svelte:fragment slot="footer">
      <button class="btn btn-ghost" type="button" on:click={closeAction} disabled={saving}>Отмена</button>
      <button
        class="btn {action === 'ban' || action === 'mute' ? 'btn-danger' : 'btn-primary'}"
        type="button"
        on:click={submitAction}
        disabled={saving}
      >
        {saving ? 'Сохраняем…' : actionTitles[action]}
      </button>
    </svelte:fragment>
  </Modal>
{/if}
