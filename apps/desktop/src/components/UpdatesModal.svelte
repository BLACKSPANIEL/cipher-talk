<script>
  // Экран «Обновления и тех. работы»: список объявлений.
  import { createEventDispatcher } from 'svelte';
  import { announcements, error, isLive, liveAnnouncements } from '../stores/announcements.js';
  import Icon from './Icon.svelte';

  const dispatch = createEventDispatcher();

  const KIND_LABEL = {
    maintenance: 'Тех. работы',
    update: 'Обновление',
    incident: 'Инцидент',
    info: 'Новость'
  };

  const KIND_ICON = {
    maintenance: 'settings',
    update: 'refresh',
    incident: 'alert',
    info: 'info'
  };

  $: items = $liveAnnouncements;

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
</script>

<!-- svelte-ignore a11y-no-static-element-interactions a11y-click-events-have-key-events -->
<div class="modal-backdrop" role="presentation" on:click|self={() => dispatch('close')}>
  <div class="modal updates-modal">
    <div class="settings-head">
      <h2>Обновления</h2>
      <button class="icon-btn" on:click={() => dispatch('close')} aria-label="Закрыть">
        <Icon name="close" size={17} />
      </button>
    </div>

    <p class="settings-hint">
      Так мы сообщаем о технических работах, обновлениях и инцидентах. Важные объявления
      также показываются полосой вверху приложения.
    </p>

    {#if $error}
      <p class="form-error">{$error}</p>
    {/if}

    {#if items.length === 0}
      <div class="updates-empty">
        <div class="empty-art empty-art-sm">
          <svg viewBox="0 0 120 120" aria-hidden="true">
            <g fill="none" stroke="rgba(255,255,255,.1)">
              <rect x="14" y="14" width="92" height="92" rx="26" transform="rotate(-10 60 60)" />
              <rect x="26" y="26" width="68" height="68" rx="20" transform="rotate(-10 60 60)" />
            </g>
            <path d="M44 60h32M44 68h20" stroke="rgba(134,239,172,.7)" stroke-width="2" stroke-linecap="round" />
            <path d="M38 46h44" stroke="rgba(74,222,128,.5)" stroke-width="2" stroke-linecap="round" />
          </svg>
        </div>
        <strong>Пока всё спокойно</strong>
        <span>Активных объявлений нет. Здесь появятся новости о работах и обновлениях.</span>
      </div>
    {:else}
      <div class="updates-list">
        {#each items as item (item.id)}
          <article class="update-card kind-{item.kind}">
            <div class="update-head">
              <span class="tag tag-{item.kind}">
                <Icon name={KIND_ICON[item.kind] ?? 'info'} size={13} />
                {KIND_LABEL[item.kind] ?? 'Объявление'}
              </span>
              {#if isLive(item)}
                <span class="update-live"><span class="status-dot"></span>Активно</span>
              {/if}
            </div>
            <h3>{item.title}</h3>
            <p>{item.body}</p>
            <span class="update-time">
              {formatDate(item.starts_at)}{#if item.ends_at} — {formatDate(item.ends_at)}{/if}
            </span>
          </article>
        {/each}
      </div>
    {/if}

    <div class="settings-actions">
      <button class="btn btn-ghost btn-block" on:click={() => dispatch('close')}>Закрыть</button>
    </div>
  </div>
</div>
