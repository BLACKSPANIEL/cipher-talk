<script>
  // Окно переписки: история, отправка, приём Realtime-событий.
  import { afterUpdate, onDestroy, onMount } from 'svelte';
  import { invoke } from '@tauri-apps/api/core';
  import { listen } from '@tauri-apps/api/event';
  import { formatDaySeparator } from '../lib/format.js';
  import { markRead } from '../stores/inbox.js';
  import Icon from './Icon.svelte';
  import Message from './Message.svelte';

  export let conversation;
  export let myId;

  let messages = [];
  let loading = true;
  let error = null;
  let draft = '';
  let sending = false;
  let scroller = null;
  let unlisten = null;
  let autoScroll = true;
  let showJump = false;

  $: items = messages.map((message, index) => ({
    message,
    mine: message.sender_id === myId,
    day: formatDaySeparator(message.created_at, messages[index - 1]?.created_at)
  }));

  function scrollToBottom() {
    if (scroller) scroller.scrollTop = scroller.scrollHeight;
  }

  async function load() {
    loading = true;
    error = null;

    try {
      messages = await invoke('list_messages', { conversationId: conversation.id });
      autoScroll = true;
      markRead(conversation.id);
    } catch (e) {
      error = String(e);
    } finally {
      loading = false;
    }
  }

  function onScroll() {
    if (!scroller) return;
    const distance = scroller.scrollHeight - scroller.scrollTop - scroller.clientHeight;
    autoScroll = distance < 120;
    showJump = distance > 320;
  }

  async function send() {
    const text = draft.trim();
    if (!text || sending) return;

    draft = '';
    sending = true;
    autoScroll = true;

    const local = {
      id: `local-${Date.now()}`,
      conversation_id: conversation.id,
      sender_id: myId,
      content: text,
      created_at: new Date().toISOString(),
      pending: true,
      failed: false
    };

    messages = [...messages, local];

    try {
      const saved = await invoke('send_message', {
        conversationId: conversation.id,
        content: text
      });

      messages = messages
        .filter((m) => m.id !== local.id && m.id !== saved.id)
        .concat({ ...saved, pending: false, failed: false });
    } catch (e) {
      messages = messages.map((m) =>
        m.id === local.id ? { ...m, pending: false, failed: true } : m
      );
      error = String(e);
    } finally {
      sending = false;
    }
  }

  function onKeydown(event) {
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault();
      send();
    }
  }

  onMount(() => {
    load();
    markRead(conversation.id);

    listen('message:new', (event) => {
      const incoming = event.payload;
      if (incoming.conversation_id !== conversation.id) return;

      markRead(conversation.id);

      const already = messages.some((m) => m.id === incoming.id);
      if (already) return;

      // Заменяем оптимистичную копию, если сервер вернул то же сообщение.
      const optimistic = messages.findIndex(
        (m) =>
          m.pending &&
          m.sender_id === incoming.sender_id &&
          m.content === incoming.content
      );

      if (optimistic >= 0) {
        const next = [...messages];
        next[optimistic] = incoming;
        messages = next;
      } else {
        messages = [...messages, incoming];
      }

      autoScroll = true;
    }).then((fn) => {
      unlisten = fn;
    });
  });

  onDestroy(() => {
    if (unlisten) unlisten();
  });

  afterUpdate(() => {
    if (autoScroll) scrollToBottom();
  });
</script>

<header class="chat-header">
  <div class="avatar chat-avatar">{(conversation.display_title || 'Ч').slice(0, 1)}</div>

  <div class="chat-heading">
    <h2>{conversation.display_title || 'Чат'}</h2>
    <p><span class="status-dot"></span>Realtime подключён</p>
  </div>

  <div class="chat-header-side">
    <span class="tag tag-accent"><Icon name="lock" size={12} />TLS</span>
  </div>
</header>

<div class="chat-body">
  <div class="messages" bind:this={scroller} on:scroll={onScroll}>
    {#if loading}
      <div class="empty"><div class="spinner"></div></div>
    {:else if error && messages.length === 0}
      <div class="empty">
        <div class="empty-inner">
          <p class="form-error">{error}</p>
          <button class="btn btn-ghost" on:click={load}>Повторить</button>
        </div>
      </div>
    {:else if messages.length === 0}
      <div class="empty">
        <div class="empty-inner">
          <div class="empty-art empty-art-sm">
            <svg viewBox="0 0 120 120" aria-hidden="true">
              <g fill="none" stroke="rgba(255,255,255,.1)">
                <rect x="14" y="14" width="92" height="92" rx="26" transform="rotate(-10 60 60)" />
                <rect x="26" y="26" width="68" height="68" rx="20" transform="rotate(-10 60 60)" />
              </g>
              <path d="M38 54a22 22 0 1 1 38 15l3 12-13-4a22 22 0 0 1-28-23z" fill="rgba(74,222,128,.14)" stroke="rgba(74,222,128,.55)" stroke-width="2" />
              <path d="M50 58h20M50 66h12" stroke="rgba(134,239,172,.8)" stroke-width="2" stroke-linecap="round" />
            </svg>
          </div>
          <h2>Здесь пока пусто</h2>
          <p>Напишите первое сообщение — оно появится у собеседника сразу.</p>
        </div>
      </div>
    {:else}
      {#each items as item (item.message.id)}
        {#if item.day}
          <div class="day-divider"><span>{item.day}</span></div>
        {/if}
        <Message message={item.message} mine={item.mine} />
      {/each}
    {/if}
  </div>

  {#if showJump}
    <button
      class="jump-btn"
      on:click={() => {
        autoScroll = true;
        showJump = false;
        scrollToBottom();
      }}
      aria-label="Прокрутить вниз"
      title="Вниз"
    >
      <Icon name="chevronDown" size={18} />
    </button>
  {/if}
</div>

<div class="composer">
  <textarea
    bind:value={draft}
    placeholder="Написать сообщение…"
    rows="1"
    on:keydown={onKeydown}
    disabled={sending}
  ></textarea>
  <button class="send-btn" on:click={send} disabled={sending || !draft.trim()} aria-label="Отправить">
    <Icon name="send" size={19} />
  </button>
</div>
