<script>
  // Список чатов: поиск, закреплённые, непрочитанные, создание личного чата.
  import { createEventDispatcher, onMount, onDestroy } from 'svelte';
  import { invoke } from '@tauri-apps/api/core';
  import { listen } from '@tauri-apps/api/event';
  import { formatListTime } from '../lib/format.js';
  import { inbox, bumpUnread, markRead, togglePin, toggleMute } from '../stores/inbox.js';
  import { uiSettings } from '../stores/settings.js';
  import { askConfirm } from '../stores/confirm.js';
  import Icon from './Icon.svelte';

  const dispatch = createEventDispatcher();

  export let activeId = null;
  export let myId = null;

  let conversations = [];
  let loading = true;
  let error = null;
  let actionInfo = null;
  let query = '';
  let search = '';
  let searchTimer = null;
  let showNew = false;
  let newUsername = '';
  let creating = false;
  let createError = null;
  let unlisten = null;

  // Контекстное меню и глобальный поиск профилей.
  let menuFor = null;
  let globalResults = [];
  let globalBusy = false;
  let globalToken = 0;
  let peerProfiles = {};

  export async function reload() {
    loading = true;
    error = null;

    try {
      conversations = await invoke('list_conversations');
      hydratePeers();
    } catch (e) {
      error = String(e);
    } finally {
      loading = false;
    }
  }

  // Подгружаем аватарки собеседников: в списке чатов приходят только id.
  async function hydratePeers() {
    const ids = [
      ...new Set(
        conversations
          .map((conversation) => peerOf(conversation))
          .filter((id) => id && !peerProfiles[id])
      )
    ];

    for (const id of ids) {
      try {
        const user = await invoke('get_user', { id });
        if (user) peerProfiles = { ...peerProfiles, [id]: user };
      } catch {
        // аватар не критичен
      }
    }
  }

  // Поиск с задержкой 300 мс: не дёргаем сервер на каждую букву.
  $: {
    clearTimeout(searchTimer);
    searchTimer = setTimeout(() => {
      search = query.trim().toLowerCase();
    }, 300);
  }

  // Локальный поиск — для 1–2 символов. С трёх символов дополнительно
  // ищем профили по всей базе.
  $: if (search.length >= 3) {
    runGlobalSearch(search);
  } else {
    globalResults = [];
    globalBusy = false;
  }

  async function runGlobalSearch(term) {
    const token = ++globalToken;
    globalBusy = true;
    try {
      const found = await invoke('search_profiles', { query: term });
      if (token === globalToken) globalResults = found ?? [];
    } catch {
      if (token === globalToken) globalResults = [];
    } finally {
      if (token === globalToken) globalBusy = false;
    }
  }

  $: ordered = [...conversations].sort((a, b) => {
    const pinnedDiff = ($inbox.pinned[b.id] ? 1 : 0) - ($inbox.pinned[a.id] ? 1 : 0);
    if (pinnedDiff) return pinnedDiff;

    const left = String(b.last_message?.created_at ?? b.created_at ?? '');
    const right = String(a.last_message?.created_at ?? a.created_at ?? '');
    return left.localeCompare(right);
  });

  $: visible = search
    ? ordered.filter((conversation) => {
        const needle = search;
        const title = displayName(conversation).toLowerCase();
        const preview = (conversation.last_message?.content || '').toLowerCase();
        return title.includes(needle) || preview.includes(needle);
      })
    : ordered;

  $: knownPeerIds = new Set(
    conversations
      .filter((conversation) => !conversation.is_group)
      .map((conversation) => peerOf(conversation))
      .filter(Boolean)
  );

  $: globalVisible = globalResults.filter(
    (user) => user.id !== myId && !knownPeerIds.has(user.id) && user.username
  );

  $: totalUnread = Object.values($inbox.unread).reduce((sum, value) => sum + value, 0);

  function title(conversation) {
    return conversation.display_title || 'Чат';
  }

  // Для личных чатов берём данные собеседника из профиля, а не заглушку «Чат».
  function peerProfile(conversation) {
    if (conversation.is_group) return null;
    const id = peerOf(conversation);
    return id ? peerProfiles[id] ?? null : null;
  }

  function displayName(conversation) {
    const peer = peerProfile(conversation);
    if (peer) {
      return (
        String(peer.display_name ?? '').trim() ||
        (peer.username ? `@${peer.username}` : title(conversation))
      );
    }
    return title(conversation);
  }

  function avatarUrl(conversation) {
    return peerProfile(conversation)?.avatar_url || conversation.display_avatar_url || '';
  }

  function avatarInitial(conversation) {
    return (displayName(conversation) || 'Ч').replace(/^@/, '').slice(0, 1).toUpperCase();
  }

  function peerOf(conversation) {
    if (conversation.is_group) return null;
    return conversation.participants?.find((item) => item.user_id !== myId)?.user_id ?? null;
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
    menuFor = null;
    dispatch('select', conversation);
  }

  function toggleMenu(conversation) {
    menuFor = menuFor === conversation.id ? null : conversation.id;
    actionInfo = null;
  }

  function closeMenu() {
    menuFor = null;
  }

  async function clearHistory(conversation) {
    const ok = await askConfirm({
      title: 'Очистить историю?',
      message: `Сообщения чата «${title(conversation)}» скроются только у вас.`,
      confirmLabel: 'Очистить'
    });
    if (!ok) return;
    closeMenu();
    try {
      await invoke('clear_conversation', { conversationId: conversation.id });
      window.dispatchEvent(
        new CustomEvent('cipher:chat-cleared', { detail: conversation.id })
      );
      await reload();
      actionInfo = 'История чата очищена';
    } catch (e) {
      error = String(e);
    }
  }

  async function deleteChat(conversation) {
    const ok = await askConfirm({
      title: 'Удалить чат?',
      message: `Чат «${title(conversation)}» исчезнет из вашего списка.`,
      confirmLabel: 'Удалить',
      danger: true
    });
    if (!ok) return;
    closeMenu();
    try {
      await invoke('leave_conversation', { conversationId: conversation.id });
      if (activeId === conversation.id) dispatch('deleted', conversation.id);
      await reload();
      actionInfo = 'Чат удалён';
    } catch (e) {
      error = String(e);
    }
  }

  async function blockPeer(conversation) {
    const peerId = peerOf(conversation);
    if (!peerId) return;
    const ok = await askConfirm({
      title: 'Заблокировать пользователя?',
      message: `«${title(conversation)}» больше не сможет писать вам.`,
      confirmLabel: 'Заблокировать',
      danger: true
    });
    if (!ok) return;
    closeMenu();
    try {
      await invoke('block_user', { userId: peerId });
      actionInfo = `Пользователь «${title(conversation)}» заблокирован`;
    } catch (e) {
      error = String(e);
    }
  }

  async function startWithUser(user) {
    if (!user?.username) return;
    creating = true;
    createError = null;
    try {
      const conversation = await invoke('start_direct_conversation', {
        username: user.username
      });
      query = '';
      search = '';
      await reload();
      markRead(conversation.id);
      dispatch('select', conversation);
    } catch (e) {
      createError = String(e);
    } finally {
      creating = false;
    }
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
    clearTimeout(searchTimer);
    if (unlisten) unlisten();
  });

  // Escape закрывает окно создания чата или контекстное меню.
  function onGlobalKeydown(event) {
    if (event.key !== 'Escape') return;
    if (menuFor) {
      menuFor = null;
      return;
    }
    if (showNew && !creating) {
      showNew = false;
    }
  }
</script>

<svelte:window on:keydown={onGlobalKeydown} on:click={closeMenu} />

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
  <input
    class="search-input"
    bind:value={query}
    placeholder="Поиск по чатам и людям"
    aria-label="Поиск по чатам и людям"
  />
  {#if query}
    <button class="search-clear" on:click={() => (query = '')} aria-label="Очистить поиск">
      <Icon name="close" size={14} />
    </button>
  {/if}
</div>

{#if actionInfo}
  <div class="sidebar-note">{actionInfo}</div>
{/if}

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
  {:else if visible.length === 0 && search.length < 3}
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
      {@const muted = Boolean($inbox.muted?.[conversation.id])}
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
        {#if avatarUrl(conversation)}
          <img class="avatar avatar-img" src={avatarUrl(conversation)} alt="" />
        {:else}
          <div class="avatar">{avatarInitial(conversation)}</div>
        {/if}

        <div class="conversation-body">
          <div class="conversation-top">
            <span class="conversation-title">
              {#if pinned}<span class="pin-mark"><Icon name="pin" size={12} /></span>{/if}
              {displayName(conversation)}
            </span>
            <span class="conversation-time">{time(conversation)}</span>
          </div>
          <div class="conversation-bottom">
            <span class="conversation-preview">{preview(conversation)}</span>
            {#if muted}
              <span class="mute-mark" title="Без уведомлений"><Icon name="bell" size={12} /></span>
            {/if}
            {#if unread > 0}
              <span class="badge">{unread > 99 ? '99+' : unread}</span>
            {/if}
          </div>
        </div>

        <button
          class="chat-menu-btn"
          on:click|stopPropagation={() => toggleMenu(conversation)}
          aria-label="Действия с чатом"
          title="Действия"
        >
          <Icon name="more" size={15} />
        </button>

        {#if menuFor === conversation.id}
          <!-- svelte-ignore a11y-no-static-element-interactions a11y-click-events-have-key-events a11y-no-noninteractive-tabindex -->
          <div class="chat-menu" role="menu" tabindex="-1" on:click|stopPropagation>
            <button role="menuitem" on:click={() => { togglePin(conversation.id); closeMenu(); }}>
              <Icon name="pin" size={14} />
              {pinned ? 'Открепить' : 'Закрепить'}
            </button>
            <button role="menuitem" on:click={() => { toggleMute(conversation.id); closeMenu(); }}>
              <Icon name="bell" size={14} />
              {muted ? 'Включить уведомления' : 'Без уведомлений'}
            </button>
            <button role="menuitem" on:click={() => { markRead(conversation.id); closeMenu(); }}>
              <Icon name="check" size={14} />
              Отметить прочитанным
            </button>
            <button role="menuitem" on:click={() => clearHistory(conversation)}>
              <Icon name="trash" size={14} />
              Очистить историю
            </button>
            <button role="menuitem" class="danger" on:click={() => deleteChat(conversation)}>
              <Icon name="close" size={14} />
              Удалить чат
            </button>
            {#if peerOf(conversation)}
              <button role="menuitem" class="danger" on:click={() => blockPeer(conversation)}>
                <Icon name="shield" size={14} />
                Заблокировать
              </button>
            {/if}
          </div>
        {/if}
      </div>
    {/each}
  {/if}

  {#if search.length >= 3}
    <div class="global-search">
      <div class="global-search-head">
        <span>Глобальный поиск</span>
        {#if globalBusy}<div class="spinner spinner-sm"></div>{/if}
      </div>
      {#if globalVisible.length === 0 && !globalBusy}
        <p class="settings-hint">Профили не найдены.</p>
      {:else}
        {#each globalVisible as user (user.id)}
          <button class="global-result" on:click={() => startWithUser(user)} disabled={creating}>
            {#if user.avatar_url}
              <img class="avatar avatar-sm avatar-img" src={user.avatar_url} alt="" />
            {:else}
              <span class="avatar avatar-sm">
                {(user.display_name || user.username || '?').replace(/^@/, '').slice(0, 1).toUpperCase()}
              </span>
            {/if}
            <span class="global-result-body">
              <strong>{user.display_name || `@${user.username}`}</strong>
              <small>@{user.username}</small>
            </span>
            <Icon name="message" size={15} />
          </button>
        {/each}
      {/if}
    </div>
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
