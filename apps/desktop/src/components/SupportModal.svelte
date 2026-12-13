<script>
  // Обращение в поддержку: пользователь отправляет тикет, админ видит его
  // в панели. Ответы приходят в уведомления (my_support_notifications).
  import { createEventDispatcher, onMount } from 'svelte';
  import { invoke } from '@tauri-apps/api/core';
  import { humanError } from '../lib/errors.js';
  import { portal } from '../lib/portal.js';
  import { toastSuccess } from '../stores/toast.js';
  import Icon from './Icon.svelte';

  const dispatch = createEventDispatcher();

  const SUBJECTS = [
    { value: 'Баг', label: 'Баг' },
    { value: 'Идея', label: 'Идея' },
    { value: 'Другое', label: 'Другое' }
  ];
  const STATUS_LABEL = {
    open: 'Открыто',
    in_progress: 'В работе',
    closed: 'Закрыто'
  };

  let subject = 'Баг';
  let message = '';
  let sending = false;
  let error = null;
  let tickets = [];

  onMount(() => {
    invoke('my_support_tickets')
      .then((rows) => (tickets = rows ?? []))
      .catch(() => {});
  });

  function formatDate(value) {
    if (!value) return '';
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? '' : date.toLocaleString('ru-RU', {
      day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit'
    });
  }

  async function send() {
    error = null;
    const clean = message.trim();
    if (!clean) {
      error = 'Напишите, что случилось.';
      return;
    }

    sending = true;
    try {
      const ticket = await invoke('create_support_ticket', { subject, message: clean });
      tickets = [ticket, ...tickets];
      message = '';
      toastSuccess('Обращение отправлено. Мы свяжемся с вами');
    } catch (e) {
      error = humanError(e, 'Не удалось отправить обращение');
    } finally {
      sending = false;
    }
  }
</script>

<div class="support-portal" use:portal>
  <div class="modal-backdrop" role="presentation">
    <button class="modal-dismiss" aria-label="Закрыть" on:click={() => !sending && dispatch('close')}></button>
    <div class="modal support-modal">
      <div class="settings-head">
        <div>
          <h2>Поддержка</h2>
          <p class="settings-hint">Опишите проблему или предложение — команда ответит в приложении.</p>
        </div>
        <button class="icon-btn" on:click={() => dispatch('close')} aria-label="Закрыть">
          <Icon name="close" size={17} />
        </button>
      </div>

      <label class="field">
        <span class="field-label">Тема</span>
        <select bind:value={subject} disabled={sending}>
          {#each SUBJECTS as item}
            <option value={item.value}>{item.label}</option>
          {/each}
        </select>
      </label>

      <label class="field">
        <span class="field-label">Сообщение</span>
        <textarea
          rows="5"
          bind:value={message}
          placeholder="Что произошло? Что вы ожидали увидеть?"
          disabled={sending}
        ></textarea>
      </label>

      {#if error}
        <p class="form-error">{error}</p>
      {/if}

      <button class="btn btn-primary btn-block" on:click={send} disabled={sending || !message.trim()}>
        {sending ? 'Отправляем…' : 'Отправить'}
      </button>

      {#if tickets.length}
        <div class="settings-section">
          <h3>Мои обращения</h3>
          <div class="settings-list">
            {#each tickets as ticket (ticket.id)}
              <div class="settings-row support-row">
                <div>
                  <strong>{ticket.subject}</strong>
                  <span>{formatDate(ticket.created_at)}</span>
                </div>
                <span class="tag">{STATUS_LABEL[ticket.status] ?? ticket.status}</span>
              </div>
              {#if ticket.admin_reply}
                <div class="report-details">Ответ: {ticket.admin_reply}</div>
              {/if}
            {/each}
          </div>
        </div>
      {/if}
    </div>
  </div>
</div>

<style>
  .support-portal {
    position: fixed;
    inset: 0;
    z-index: 140;
    display: grid;
    place-items: center;
    padding: 24px;
    pointer-events: none;
  }

  .support-modal {
    max-width: 520px;
    pointer-events: auto;
  }

  .support-row {
    align-items: flex-start;
  }

  .support-row strong,
  .support-row span {
    display: block;
    text-align: left;
    white-space: normal;
  }
</style>
