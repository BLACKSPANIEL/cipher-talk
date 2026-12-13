<script>
  import { onMount } from 'svelte';
  import Icon from '../components/Icon.svelte';
  import Modal from '../components/Modal.svelte';
  import { humanError } from '../lib/errors.js';
  import { formatDateTime, shortId } from '../lib/format.js';
  import { PERMISSION_KEYS, hasPermission, loadRoles, roles, myPermissions } from '../stores/roles.js';
  import { capabilities } from '../stores/session.js';
  import { rpc, select } from '../lib/supabase.js';
  import { askConfirm } from '../stores/confirm.js';
  import { toastError, toastSuccess } from '../stores/toast.js';

  const emptyForm = () => ({
    name: '',
    weight: 20,
    color: '#22c55e',
    permissions: Object.fromEntries(PERMISSION_KEYS.map((item) => [item.key, false]))
  });

  let loading = true;
  let busy = false;
  let error = '';
  let form = emptyForm();
  let modalOpen = false;
  let assignment = { userId: '', roleId: '' };
  let users = [];
  let userCounts = {};

  $: isOwner = Boolean($capabilities?.is_owner || ($capabilities?.weight ?? 0) >= 100);

  onMount(() => {
    load();
  });

  async function load() {
    loading = true;
    try {
      await loadRoles();
      const rows = await select('profiles', 'select=id,username,display_name,role,role_id');
      users = Array.isArray(rows) ? rows : [];
      userCounts = {};
      for (const user of users) {
        const key = user.role_id || user.role;
        if (key) userCounts[key] = (userCounts[key] ?? 0) + 1;
      }
    } catch (loadError) {
      toastError(humanError(loadError, 'Не удалось загрузить роли'));
    } finally {
      loading = false;
    }
  }

  function openCreate() {
    form = emptyForm();
    error = '';
    modalOpen = true;
  }

  async function createRole() {
    error = '';
    if (form.name.trim().length < 2) {
      error = 'Название должно быть не короче 2 символов.';
      return;
    }
    const weight = Number(form.weight);
    if (!Number.isInteger(weight) || weight < 1 || weight > 99) {
      error = 'Вес должен быть целым числом от 1 до 99.';
      return;
    }

    busy = true;
    try {
      await rpc('create_custom_role', {
        p_name: form.name.trim(),
        p_weight: weight,
        p_color: form.color,
        p_permissions: form.permissions
      });
      modalOpen = false;
      toastSuccess('Роль создана');
      await load();
    } catch (createError) {
      error = humanError(createError, 'Не удалось создать роль');
      toastError(error);
    } finally {
      busy = false;
    }
  }

  async function assignRole() {
    if (!assignment.userId || !assignment.roleId) {
      toastError('Выберите пользователя и роль.');
      return;
    }
    busy = true;
    try {
      await rpc('assign_user_role', {
        p_user_id: assignment.userId,
        p_role_id: assignment.roleId
      });
      toastSuccess('Роль назначена');
      assignment = { userId: '', roleId: '' };
      await load();
    } catch (assignError) {
      toastError(humanError(assignError, 'Не удалось назначить роль'));
    } finally {
      busy = false;
    }
  }

  function permissionList(role) {
    return PERMISSION_KEYS.filter((item) => role?.permissions?.[item.key])
      .map((item) => item.label)
      .join(' · ');
  }
</script>

<div class="roles-page">
  <div class="panel-head">
    <div>
      <h2>Роли и права</h2>
      <p>Системные роли и кастомные роли Владельца. Права хранятся в `roles.permissions`.</p>
    </div>
    <div class="panel-head-actions">
      <span class="pill">{$roles.length}</span>
      <button class="btn btn-primary btn-sm" type="button" on:click={openCreate} disabled={!isOwner}>
        <Icon name="plus" size={15} />
        Создать роль
      </button>
    </div>
  </div>

  {#if !isOwner}
    <div class="callout">
      <Icon name="shield" size={17} />
      <span>Создание и назначение ролей доступно только Владельцу.</span>
    </div>
  {/if}

  {#if loading}
    <div class="empty-state">
      <span class="spinner"></span>
      <p>Загружаем роли…</p>
    </div>
  {:else}
    <div class="table-wrap">
      <table>
        <thead>
          <tr>
            <th>Название</th>
            <th>Вес</th>
            <th>Цвет</th>
            <th>Пользователей</th>
            <th>Тип</th>
          </tr>
        </thead>
        <tbody>
          {#each $roles as role (role.id)}
            <tr>
              <td>
                <strong>{role.name}</strong>
                <small>{permissionList(role) || 'без прав'}</small>
              </td>
              <td class="mono">{role.weight}</td>
              <td>
                <span class="color-dot" style={`background:${role.color || '#22c55e'}`}></span>
                <span class="mono small">{role.color || '—'}</span>
              </td>
              <td class="mono">{userCounts[role.id] ?? 0}</td>
              <td>
                <span class="pill" class:pill-accent={role.is_system}>
                  {role.is_system ? 'Системная' : 'Кастомная'}
                </span>
              </td>
            </tr>
          {/each}
        </tbody>
      </table>
    </div>

    <section class="glass panel assign-panel">
      <div class="panel-head">
        <div>
          <h2>Назначить роль</h2>
          <p>Системная роль меняет `profiles.role`; кастомная добавляет права через `role_id`.</p>
        </div>
      </div>
      <div class="assign-grid">
        <label class="field">
          <span>Пользователь</span>
          <select bind:value={assignment.userId} disabled={busy || !isOwner}>
            <option value="">Выберите пользователя</option>
            {#each users as user (user.id)}
              <option value={user.id}>{user.display_name || `@${user.username || shortId(user.id)}`}</option>
            {/each}
          </select>
        </label>
        <label class="field">
          <span>Роль</span>
          <select bind:value={assignment.roleId} disabled={busy || !isOwner}>
            <option value="">Выберите роль</option>
            {#each $roles as role (role.id)}
              <option value={role.id}>{role.name} · вес {role.weight}</option>
            {/each}
          </select>
        </label>
        <button
          class="btn btn-primary"
          type="button"
          on:click={assignRole}
          disabled={busy || !isOwner || !assignment.userId || !assignment.roleId}
        >
          Назначить
        </button>
      </div>
    </section>

    <section class="glass panel permissions-panel">
      <div class="panel-head">
        <div>
          <h2>Мои права</h2>
          <p>Значения приходят из RPC `user_permissions()` по текущей роли.</p>
        </div>
      </div>
      <div class="permission-chips">
        {#each PERMISSION_KEYS as item}
          <span class="chip" class:on={$myPermissions?.[item.key]}>
            <Icon name={$myPermissions?.[item.key] ? 'check' : 'x'} size={13} />
            {item.label}
          </span>
        {/each}
      </div>
    </section>
  {/if}
</div>

{#if modalOpen}
  <Modal title="Создать роль" subtitle="Вес от 1 до 99, цвет и права доступа" onClose={() => (modalOpen = false)}>
    <label class="field">
      <span>Название</span>
      <input bind:value={form.name} maxlength="40" placeholder="Например, Модератор чатов" disabled={busy} />
    </label>

    <div class="form-row">
      <label class="field">
        <span>Вес</span>
        <input type="number" min="1" max="99" bind:value={form.weight} disabled={busy} />
      </label>
      <label class="field">
        <span>Цвет бейджа</span>
        <input type="color" bind:value={form.color} disabled={busy} />
      </label>
    </div>

    <div class="permission-list">
      <span class="field-label">Права доступа</span>
      {#each PERMISSION_KEYS as item}
        <label class="check-row">
          <input type="checkbox" bind:checked={form.permissions[item.key]} disabled={busy} />
          <span>{item.label}</span>
        </label>
      {/each}
    </div>

    {#if error}
      <div class="form-error"><Icon name="alert" size={16} /><span>{error}</span></div>
    {/if}

    <div slot="footer" class="modal-actions-row">
      <button class="btn btn-ghost btn-sm" type="button" on:click={() => (modalOpen = false)} disabled={busy}>
        Отмена
      </button>
      <button class="btn btn-primary btn-sm" type="button" on:click={createRole} disabled={busy}>
        {busy ? 'Создаём…' : 'Создать'}
      </button>
    </div>
  </Modal>
{/if}

<style>
  .panel-head {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;
    gap: 16px;
    margin-bottom: 16px;
  }

  .panel-head h2 {
    margin: 0 0 4px;
    font-size: 15px;
  }

  .panel-head p {
    margin: 0;
    color: var(--text-muted, #8b949e);
    font-size: 12px;
  }

  .panel-head-actions {
    display: flex;
    align-items: center;
    gap: 8px;
  }

  .table-wrap {
    overflow-x: auto;
    border: 1px solid var(--line, rgba(255, 255, 255, 0.1));
    border-radius: 14px;
  }

  table {
    width: 100%;
    border-collapse: collapse;
    font-size: 12px;
  }

  th,
  td {
    padding: 11px 13px;
    text-align: left;
    border-bottom: 1px solid var(--line, rgba(255, 255, 255, 0.08));
  }

  th {
    color: var(--text-muted, #8b949e);
    font-size: 10px;
    text-transform: uppercase;
    letter-spacing: 0.1em;
  }

  tbody tr:last-child td {
    border-bottom: 0;
  }

  td small {
    display: block;
    color: var(--text-muted, #8b949e);
    font-size: 10px;
    margin-top: 3px;
  }

  .mono {
    font-family: var(--mono, monospace);
  }

  .small {
    font-size: 10px;
  }

  .color-dot {
    display: inline-block;
    width: 12px;
    height: 12px;
    border-radius: 50%;
    margin-right: 6px;
    vertical-align: middle;
    border: 1px solid rgba(255, 255, 255, 0.25);
  }

  .assign-panel,
  .permissions-panel {
    padding: 18px;
    margin-top: 18px;
  }

  .assign-grid {
    display: grid;
    grid-template-columns: 1fr 1fr auto;
    gap: 12px;
    align-items: end;
  }

  .form-row {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 12px;
  }

  .permission-list,
  .permission-chips {
    display: grid;
    gap: 5px;
    margin: 8px 0 14px;
  }

  .permission-chips {
    grid-template-columns: repeat(auto-fill, minmax(210px, 1fr));
  }

  .check-row {
    display: flex;
    align-items: center;
    gap: 8px;
    font-size: 12px;
    cursor: pointer;
  }

  .check-row input {
    accent-color: #22c55e;
  }

  .chip {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    padding: 7px 10px;
    border-radius: 9px;
    border: 1px solid var(--line, rgba(255, 255, 255, 0.1));
    font-size: 11px;
    color: var(--text-muted, #8b949e);
  }

  .chip.on {
    border-color: rgba(34, 197, 94, 0.4);
    background: rgba(34, 197, 94, 0.1);
    color: #4ade80;
  }

  .modal-actions-row {
    display: flex;
    gap: 8px;
    justify-content: flex-end;
  }

  .empty-state {
    display: grid;
    place-items: center;
    gap: 10px;
    padding: 40px 0;
    color: var(--text-muted, #8b949e);
  }
</style>
