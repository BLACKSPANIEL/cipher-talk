<script>
  import { onMount } from 'svelte';
  import Icon from '../components/Icon.svelte';
  import Modal from '../components/Modal.svelte';
  import { humanError } from '../lib/errors.js';
  import { formatDateTime, shortId } from '../lib/format.js';
  import { rpc } from '../lib/supabase.js';
  import { askConfirm } from '../stores/confirm.js';
  import { capabilities } from '../stores/session.js';
  import { toastError, toastSuccess } from '../stores/toast.js';

  const FILTERS = [
    { value: 'all', label: 'Все' },
    { value: 'open', label: 'Открытые' },
    { value: 'in_progress', label: 'В работе' },
    { value: 'closed', label: 'Закрытые' }
  ];
  const STATUS_LABEL = {
    open: 'Открыто',
    in_progress: 'В работе',
    closed: 'Закрыто'
  };

  let tickets = [];
  let filter = 'all';
  let loading = true;
  let busy = false;
  let selected = null;
  let reply = '';

  onMount(() => load());

  async function load() {
    loading = true;
    try {
      const rows = await rpc('admin_support_tickets', {
        p_status: filter === 'all' ? null : filter
      });
      tickets = Array.isArray(rows) ? rows : [];
    } catch (error) {
      toastError(humanError(error, 'Не удалось загрузить обращения'));
      tickets = [];
    } finally {
      loading = false;
    }
  }

  async function setStatus(status) {
    if (!selected) return;
    busy = true;
    try {
      const updated = await rpc('admin_support_ticket_update', {
        p_ticket_id: selected.id,
        p_status: status,
        p_reply: null
      });
      if (Array.isArray(updated)) selected = updated[0] ?? selected;
      else selected = updated ?? selected;
      toastSuccess(status === 'closed' ? 'Обращение закрыто' : 'Обращение взято в работу');
      await load();
    } catch (error) {
      toastError(humanError(error, 'Не удалось изменить статус'));
    } finally {
      busy = false;
    }
  }

  async function sendReply() {
    if (!selected || !reply.trim()) return;
    busy = true;
    try {
      const updated = await rpc('admin_support_ticket_update', {
        p_ticket_id: selected.id,
        p_status: selected.status,
        p_reply: reply.trim()
      });
      if (Array.isArray(updated)) selected = updated[0] ?? selected;
      else selected = updated ?? selected;
      reply = '';
      toastSuccess('Ответ отправлен пользователю');
      await load();
    } catch (error) {
      toastError(humanError(error, 'Не удалось отправить ответ'));
    } finally {
      busy = false;
    }
  }

  function openTicket(ticket) {
    selected = ticket;
    reply = ticket.admin_reply ?? '';
  }
</script>

<div class="support-page">
  <div class="panel-head">
    <div>
      <h2>Обращения пользователей</h2>
      <p>Входящие тикеты из Desktop и Android-клиентов.</p>
    </div>
    <div class="panel-head-actions">
      <span class="pill">{tickets.length}</span>
      <button class="btn btn-ghost btn-sm" type="button" on:click={load} disabled={loading}>
        <Icon name="refresh" size={15} />
        Обновить
      </button>
    </div>
  </div>

  <div class="filters">
    {#each FILTERS as item}
      <button
        class="filter"
        class:active={filter === item.value}
        type="button"
        on:click={() => { filter = item.value; load(); }}
      >
        {item.label}
      </button>
    {/each}
  </div>

  {#if loading}
    <div class="empty-state">
      <span class="spinner"></span>
      <p>Загружаем обращения…</p>
    </div>
  {:else if tickets.length === 0}
    <div class="empty-state">
      <p>Обращений с таким статусом нет.</p>
    </div>
  {:else}
    <div class="table-wrap">
      <table>
        <thead>
          <tr>
            <th>ID</th>
            <th>Пользователь</th>
            <th>Тема</th>
            <th>Статус</th>
            <th>Дата</th>
          </tr>
        </thead>
        <tbody>
          {#each tickets as ticket (ticket.id)}
            <tr on:click={() => openTicket(ticket)} class="clickable">
              <td class="mono">{shortId(ticket.id)}</td>
              <td>
                {ticket.display_name || (ticket.username ? `@${ticket.username}` : '—')}
                {#if ticket.username}<small>@{ticket.username}</small>{/if}
              </td>
              <td>{ticket.subject}</td>
              <td><span class="status status-{ticket.status}">{STATUS_LABEL[ticket.status] ?? ticket.status}</span></td>
              <td>{formatDateTime(ticket.created_at)}</td>
            </tr>
          {/each}
        </tbody>
      </table>
    </div>
  {/if}
</div>

{#if selected}
  <Modal
    title={`Обращение #${shortId(selected.id)}`}
    subtitle={`${selected.display_name || selected.username || 'Пользователь'} · ${formatDateTime(selected.created_at)}`}
    width="640px"
    onClose={() => (selected = null)}
  >
    <div class="ticket-head">
      <strong>{selected.subject}</strong>
      <span class="status status-{selected.status}">{STATUS_LABEL[selected.status] ?? selected.status}</span>
    </div>
    <div class="ticket-body">{selected.message}</div>

    {#if selected.admin_reply}
      <div class="ticket-reply">
        <span>Предыдущий ответ</span>
        <p>{selected.admin_reply}</p>
      </div>
    {/if}

    <label class="field">
      <span>Ответ пользователю</span>
      <textarea rows="4" bind:value={reply} placeholder="Напишите ответ…" disabled={busy}></textarea>
    </label>

    <div slot="footer" class="modal-actions-row">
      <button
        class="btn btn-ghost btn-sm"
        type="button"
        on:click={() => setStatus('in_progress')}
        disabled={busy || selected.status === 'in_progress'}
      >
        Взять в работу
      </button>
      <button
        class="btn btn-ghost btn-sm"
        type="button"
        on:click={() => setStatus('closed')}
        disabled={busy || selected.status === 'closed'}
      >
        Закрыть
      </button>
      <button class="btn btn-primary btn-sm" type="button" on:click={sendReply} disabled={busy || !reply.trim()}>
        Ответить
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
    margin-bottom: 18px;
  }

  .panel-head h2 {
    margin: 0 0 4px;
    font-size: 16px;
  }

  .panel-head p {
    margin: 0;
    color: var(--text-muted, #8b949e);
    font-size: 12px;
  }

  .panel-head-actions {
    display: flex;
    gap: 8px;
    align-items: center;
  }

  .filters {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
    margin-bottom: 16px;
  }

  .filter {
    padding: 7px 12px;
    border-radius: 9px;
    border: 1px solid var(--line, rgba(255, 255, 255, 0.1));
    color: var(--text-muted, #8b949e);
    font-size: 12px;
  }

  .filter.active {
    background: rgba(34, 197, 94, 0.14);
    border-color: rgba(34, 197, 94, 0.4);
    color: #4ade80;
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

  .clickable {
    cursor: pointer;
  }

  .clickable:hover {
    background: rgba(255, 255, 255, 0.03);
  }

  td small {
    display: block;
    color: var(--text-muted, #8b949e);
    font-size: 10px;
  }

  .mono {
    font-family: var(--mono, monospace);
  }

  .status {
    display: inline-block;
    padding: 3px 8px;
    border-radius: 999px;
    font-size: 10px;
    font-weight: 700;
  }

  .status-open {
    background: rgba(34, 197, 94, 0.16);
    color: #4ade80;
  }

  .status-in_progress {
    background: rgba(96, 165, 250, 0.16);
    color: #93c5fd;
  }

  .status-closed {
    background: rgba(148, 163, 184, 0.16);
    color: #cbd5e1;
  }

  .ticket-head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    margin-bottom: 12px;
  }

  .ticket-body {
    padding: 14px;
    border-radius: 12px;
    border: 1px solid var(--line, rgba(255, 255, 255, 0.1));
    background: rgba(255, 255, 255, 0.02);
    white-space: pre-wrap;
    line-height: 1.55;
  }

  .ticket-reply {
    margin-top: 14px;
    padding: 12px;
    border-left: 2px solid #22c55e;
    background: rgba(34, 197, 94, 0.06);
    border-radius: 0 10px 10px 0;
  }

  .ticket-reply span {
    font-size: 10px;
    text-transform: uppercase;
    letter-spacing: 0.1em;
    color: #4ade80;
  }

  .ticket-reply p {
    margin: 5px 0 0;
    white-space: pre-wrap;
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
