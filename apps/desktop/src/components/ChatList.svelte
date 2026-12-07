<script>
  // Список чатов: поиск, закреплённые, непрочитанные, создание личного чата.
  import { createEventDispatcher, onMount, onDestroy } from 'svelte';
  import { invoke } from '@tauri-apps/api/core';
  import { listen } from '@tauri-apps/api/event';
  import { formatListTime } from '../lib/format.js';
  import { inbox, bumpUnread, markRead, togglePin } from '../stores/inbox.js';
  import { uiSettings } from '../stores/settings.js';
  import Icon from './Icon.svelte';

  const dispatch = createEventDispatcher();

  export let activeId = null;
  export let myId = null;

  let conversations = [];
  let loading = true;
  let error = null;
  let query = '';
  let showNew = false;
  let newUsername = '';
  let creating = false;
  let createError = null;
  let unlisten = null;

  export async function reload() {
    loading = true;
    error = null;

    try {
      conversations = await invoke('list_conversations');
    } catch (e) {
      error = String(e);
    } finally {
      loading = false;
    }
  }

  $: ordered = [...conversations].sort((a, b) => {
    const pinnedDiff = ($inbox.pinned[b.id] ? 1 : 0) - ($inbox.pinned[a.id] ? 1 : 0);
    if (pinnedDiff) return pinnedDiff;

    const left = String(b.last_message?.created_at ?? b.created_at ?? '');
    const right = String(a.last_message?.created_at ?? a.created_at ?? '');
    return left.localeCompare(right);
  });

  $: visible = query.trim()
    ? ordered.filter((conversation) => {
        const needle = query.trim().toLowerCase();
        const title = (conversation.display_title || 'Чат').toLowerCase();
        const preview = (conversation.last_message?.content || '').toLowerCase();
        return title.includes(needle) || preview.includes(needle);
      })
    : ordered;

  $: totalUnread = Object.values($inbox.unread).reduce((sum, value) => sum + value, 0);

  function title(conversation) {
    return conversation.display_title || 'Чат';
  }

  function preview(conversation) {
    if ($uiSettings.hidePreviews) return 'Текст сообщения скрыт';
    return conversation.last_message?.content ?? 'Нет сообщений';
  }

  function time(conversation) {
    return formatListTime(conversation.last_message?.created_at ?? conversation.created_at);
  }

  function open(conversation) {
    markRead(conversation.id);
    dispatch('select', conversation);
  }

  async function createChat() {
    const username = newUsername.trim();
    if (!username) return;

    creating = true;
    createError = null;

    try {
      const conversation = await invoke('start_direct_conversation', { username });
      showNew = false;
      newUsername = '';
      await reload();
      markRead(conversation.id);
      dispatch('select', conversation);
    } catch (e) {
      createError = String(e);
    } finally {
      creating = false;
    }
  }

  onMount(() => {
    reload();

    listen('message:new', (event) => {
      const message = event.payload;
      const index = conversations.findIndex((c) => c.id === message.conversation_id);

      if (index < 0) {
        // Новый чат появился на другом устройстве — обновляем список.
        reload();
        return;
      }

      conversations = conversations.map((conversation) =>
        conversation.id === message.conversation_id
          ? { ...conversation, last_message: message }
          : conversation
      );

      if (message.conversation_id === activeId) {
        markRead(message.conversation_id);
      } else if (message.sender_id !== myId) {
        bumpUnread(message.conversation_id);
      }
    }).then((fn) => {
      unlisten = fn;
    });
  });

  onDestroy(() => {
    if (unlisten) unlisten();
  });

  // Escape закрывает окно создания чата, если оно открыто.
  function onGlobalKeydown(event) {
    if (event.key === 'Escape' && showNew && !creating) {
      showNew = false;
    }
  }
</script>

<svelte:window on:keydown={onGlobalKeydown} />

<div class="brand">
  <div class="brand-mark">C</div>
  <div class="brand-text">
    <h1>Cipher Talk</h1>
    <p>{totalUnread > 0 ? `Непрочитанных: ${totalUnread}` : 'Твои разговоры. Только твои.'}</p>
  </div>
</div>

<div class="sidebar-actions">
  <button class="btn btn-primary btn-block" on:click={() => (showNew = true)}>
    <Icon name="plus" size={17} />
    Новый чат
  </button>
</div>

<div class="search-wrap">
  <span class="search-icon"><Icon name="search" size={16} /></span>
  <input class="search-input" bind:value={query} placeholder="Поиск по чатам" aria-label="Поиск по чатам" />
  {#if query}
    <button class="search-clear" on:click={() => (query = '')} aria-label="Очистить поиск">
      <Icon name="close" size={14} />
    </button>
  {/if}
</div>

<div class="conversation-list" class:compact={$uiSettings.compactChats}>
  {#if loading && conversations.length === 0}
    <div class="empty"><div class="spinner"></div></div>
  {:else if error && conversations.length === 0}
    <div class="empty">
      <div class="empty-inner">
        <p class="form-error">{error}</p>
        <button class="btn btn-ghost" on:click={reload}>Повторить</button>
      </div>
    </div>
  {:else if conversations.length === 0}
    <div class="empty">
      <div class="empty-inner">
        <div class="empty-art empty-art-sm">
          <svg viewBox="0 0 120 120" aria-hidden="true">
            <g fill="none" stroke="rgba(255,255,255,.1)">
              <rect x="14" y="14" width="92" height="92" rx="26" transform="rotate(-10 60 60)" />
              <rect x="26" y="26" width="68" height="68" rx="20" transform="rotate(-10 60 60)" />
            </g>
            <path d="M38 54a22 22 0 1 1 38 15l3 12-13-4a22 22 0 0 1-28-23z" fill="rgba(74,222,128,.14)" stroke="rgba(74,222,128,.55)" stroke-width="2" />
          </svg>
        </div>
        <h2>Пока тихо</h2>
        <p>Создайте чат по username собеседника — он появится здесь.</p>
      </div>
    </div>
  {:else if visible.length === 0}
    <div class="empty">
      <div class="empty-inner">
        <h2>Ничего не найдено</h2>
        <p>Попробуйте другой запрос.</p>
      </div>
    </div>
  {:else}
    {#each visible as conversation (conversation.id)}
      {@const unread = $inbox.unread[conversation.id] ?? 0}
      {@const pinned = Boolean($inbox.pinned[conversation.id])}
      <div
        class="conversation"
        class:active={conversation.id === activeId}
        role="button"
        tabindex="0"
        on:click={() => open(conversation)}
        on:keydown={(event) => {
          if (event.key === 'Enter' || event.key === ' ') {
            event.preventDefault();
            open(conversation);
          }
        }}
      >
        <div class="avatar">{(title(conversation) || 'Ч').slice(0, 1)}</div>

        <div class="conversation-body">
          <div class="conversation-top">
            <span class="conversation-title">
              {#if pinned}<span class="pin-mark"><Icon name="pin" size={12} /></span>{/if}
              {title(conversation)}
            </span>
            <span class="conversation-time">{time(conversation)}</span>
          </div>
          <div class="conversation-bottom">
            <span class="conversation-preview">{preview(conversation)}</span>
            {#if unread > 0}
              <span class="badge">{unread > 99 ? '99+' : unread}</span>
            {/if}
          </div>
        </div>

        <button
          class="pin-btn"
          class:pinned
          on:click|stopPropagation={() => togglePin(conversation.id)}
          aria-label={pinned ? 'Открепить чат' : 'Закрепить чат'}
          title={pinned ? 'Открепить' : 'Закрепить'}
        >
          <Icon name="pin" size={14} />
        </button>
      </div>
    {/each}
  {/if}
</div>

{#if showNew}
  <!-- svelte-ignore a11y-no-static-element-interactions a11y-click-events-have-key-events -->
  <div
    class="modal-backdrop"
    role="presentation"
    on:click|self={() => !creating && (showNew = false)}
  >
    <div class="modal new-chat-modal">
      <div class="modal-icon"><Icon name="message" size={22} /></div>
      <h2>Новый чат</h2>
      <p>Введите username пользователя Cipher Talk.</p>

      <div class="field">
        <label for="new-username">Username</label>
        <input
          id="new-username"
          bind:value={newUsername}
          placeholder="username"
          disabled={creating}
          on:keydown={(e) => e.key === 'Enter' && createChat()}
        />
      </div>

      {#if createError}
        <p class="form-error">{createError}</p>
      {/if}

      <div class="modal-actions">
        <button class="btn btn-ghost" on:click={() => (showNew = false)} disabled={creating}>
          Отмена
        </button>
        <button
          class="btn btn-primary"
          on:click={createChat}
          disabled={creating || !newUsername.trim()}
        >
          {creating ? 'Создаём…' : 'Создать'}
        </button>
      </div>
    </div>
  </div>
{/if}
