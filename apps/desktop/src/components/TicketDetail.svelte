<script>
  // Детали обращения в админ-панели: статус и ответ пользователю.
  import { createEventDispatcher } from 'svelte';
  import { invoke } from '@tauri-apps/api/core';
  import { humanError } from '../lib/errors.js';
  import { portal } from '../lib/portal.js';
  import { toastSuccess } from '../stores/toast.js';
  import Icon from './Icon.svelte';

  export let ticket = null;

  const dispatch = createEventDispatcher();

  const STATUS_LABEL = {
    open: 'Открыто',
    in_progress: 'В работе',
    closed: 'Закрыто'
  };

  let reply = '';
  let busy = false;
  let error = null;

  $: if (ticket) {
    reply = ticket.admin_reply ?? '';
    error = null;
  }

  function formatDate(value) {
    if (!value) return '';
    const date = new Date(value);
    return Number.isNaN(date.getTime())
      ? ''
      : date.toLocaleString('ru-RU', {
          day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit'
        });
  }

  async function setStatus(status) {
    busy = true;
    error = null;
    try {
      const updated = await invoke('admin_support_ticket_update', {
        ticketId: ticket.id,
        status,
        reply: null
      });
      ticket = updated;
      toastSuccess(status === 'closed' ? 'Обращение закрыто' : 'Обращение взято в работу');
      dispatch('updated', updated);
    } catch (e) {
      error = humanError(e, 'Не удалось изменить статус');
    } finally {
      busy = false;
    }
  }

  async function sendReply() {
    if (!reply.trim()) {
      error = 'Введите текст ответа.';
      return;
    }
    busy = true;
    error = null;
    try {
      const updated = await invoke('admin_support_ticket_update', {
        ticketId: ticket.id,
        status: ticket.status,
        reply: reply.trim()
      });
      ticket = updated;
      toastSuccess('Ответ отправлен пользователю');
      dispatch('updated', updated);
    } catch (e) {
      error = humanError(e, 'Не удалось отправить ответ');
    } finally {
      busy = false;
    }
  }
</script>

<div class="ticket-portal" use:portal>
  <div class="modal-backdrop" role="presentation">
    <button class="modal-dismiss" aria-label="Закрыть" on:click={() => dispatch('close')}></button>
    <div class="modal ticket-modal">
      <div class="settings-head">
        <div>
          <h2>Обращение #{ticket.id.slice(0, 8)}</h2>
          <p class="admin-sub">
            {ticket.display_name || (ticket.username ? `@${ticket.username}` : 'Пользователь')} ·
            {formatDate(ticket.created_at)}
          </p>
        </div>
        <button class="icon-btn" on:click={() => dispatch('close')} aria-label="Закрыть">
          <Icon name="close" size={17} />
        </button>
      </div>

      <div class="ticket-head">
        <strong>{ticket.subject}</strong>
        <span class="tag">{STATUS_LABEL[ticket.status] ?? ticket.status}</span>
      </div>

      <div class="report-details">{ticket.message}</div>

      {#if ticket.admin_reply}
        <div class="settings-section">
          <h3>Предыдущий ответ</h3>
          <div class="report-details">{ticket.admin_reply}</div>
        </div>
      {/if}

      <div class="settings-section">
        <h3>Ответ пользователю</h3>
        <textarea rows="4" bind:value={reply} placeholder="Напишите ответ…" disabled={busy}></textarea>
      </div>

      {#if error}<p class="form-error">{error}</p>{/if}

      <div class="modal-actions">
        <button
          class="btn btn-ghost"
          on:click={() => setStatus('in_progress')}
          disabled={busy || ticket.status === 'in_progress'}
        >
          Взять в работу
        </button>
        <button
          class="btn btn-ghost"
          on:click={() => setStatus('closed')}
          disabled={busy || ticket.status === 'closed'}
        >
          Закрыть
        </button>
        <button class="btn btn-primary" on:click={sendReply} disabled={busy || !reply.trim()}>
          {busy ? 'Отправляем…' : 'Ответить'}
        </button>
      </div>
    </div>
  </div>
</div>

<style>
  .ticket-portal {
    position: fixed;
    inset: 0;
    z-index: 150;
    display: grid;
    place-items: center;
    padding: 24px;
    pointer-events: none;
  }

  .ticket-modal {
    max-width: 600px;
    pointer-events: auto;
  }

  .ticket-head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    margin-bottom: 12px;
  }
</style>
