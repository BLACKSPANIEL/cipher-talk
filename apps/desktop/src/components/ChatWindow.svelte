<script>
  // Окно переписки: история, отправка, приём Realtime-событий.
  import { afterUpdate, onDestroy, onMount } from 'svelte';
  import { invoke } from '@tauri-apps/api/core';
  import { listen } from '@tauri-apps/api/event';
  import { formatDaySeparator } from '../lib/format.js';
  import { markRead } from '../stores/inbox.js';
  import { uiSettings } from '../stores/settings.js';
  import { humanError } from '../lib/errors.js';
  import { toastError, toastSuccess } from '../stores/toast.js';
  import { askConfirm } from '../stores/confirm.js';
  import Icon from './Icon.svelte';
  import Message from './Message.svelte';
  import StickerPicker from './StickerPicker.svelte';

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

  let showStickers = false;
  let replyTo = null;
  let forwardMessage = null;
  let forwardTarget = '';
  let forwardBusy = false;
  let conversations = [];
  let stickerCache = {};
  let showProfile = false;

  let showReport = false;
  let reportReason = 'spam';
  let reportDetails = '';
  let reportBusy = false;
  let reportDone = false;
  let reportError = null;

  const REPORT_REASONS = [
    { value: 'spam', label: 'Спам и реклама' },
    { value: 'abuse', label: 'Оскорбления и угрозы' },
    { value: 'fraud', label: 'Мошенничество' },
    { value: 'other', label: 'Другое' }
  ];

  // Жалоба доступна только в личном чате: в группе неясно, на кого жалуются.
  $: peerId = conversation.is_group
    ? null
    : conversation.participants?.find((item) => item.user_id !== myId)?.user_id ?? null;

  let peer = null;
  let nowTick = Date.now();

  $: if (peerId) loadPeer(peerId);

  async function loadPeer(id) {
    try {
      peer = await invoke('get_user', { id });
      nowTick = Date.now();
    } catch {
      peer = null;
    }
  }

  function relativeSeen(value) {
    const seen = value ? Date.parse(value) : 0;
    if (!seen) return '';
    const diff = Math.max(0, Date.now() - seen);
    const minutes = Math.floor(diff / 60000);
    if (minutes < 1) return 'только что';
    if (minutes < 60) return `${minutes} мин назад`;
    const hours = Math.floor(minutes / 60);
    if (hours < 24) return `${hours} ч назад`;
    const days = Math.floor(hours / 24);
    if (days < 30) return `${days} дн назад`;
    return new Date(seen).toLocaleDateString('ru-RU');
  }

  $: peerOnline = (() => {
    if (!peer) return false;
    if (peer.status === 'offline') return false;
    const seen = peer.last_seen_at ? Date.parse(peer.last_seen_at) : 0;
    return seen > 0 && nowTick - seen < 2 * 60 * 1000;
  })();

  $: peerStatus = conversation.is_group
    ? 'Групповой чат'
    : peer
      ? peerOnline
        ? 'В сети'
        : peer.status === 'away'
          ? `Отошёл · ${relativeSeen(peer.last_seen_at)}`
          : peer.last_seen_at
            ? `Был(а) ${relativeSeen(peer.last_seen_at)}`
            : 'Не в сети'
      : 'Не в сети';

  function openReport() {
    showReport = true;
    reportDone = false;
    reportError = null;
    reportDetails = '';
    reportReason = 'spam';
  }

  async function submitReport() {
    if (!peerId || reportBusy) return;

    reportBusy = true;
    reportError = null;

    try {
      await invoke('create_report', {
        reportedId: peerId,
        conversationId: conversation.id,
        reason: reportReason,
        details: reportDetails.trim() || null
      });
      reportDone = true;
    } catch (e) {
      reportError = humanError(e, 'Не удалось отправить жалобу');
    } finally {
      reportBusy = false;
    }
  }

  $: cutoff =
    $uiSettings.autoDeleteHours > 0
      ? Date.now() - $uiSettings.autoDeleteHours * 60 * 60 * 1000
      : 0;

  $: visibleMessages = cutoff
    ? messages.filter((message) => {
        const created = message.created_at ? Date.parse(message.created_at) : Date.now();
        return Number.isNaN(created) || created >= cutoff;
      })
    : messages;

  $: replyMap = new Map(messages.map((item) => [item.id, item]));

  $: items = visibleMessages.map((message, index) => ({
    message,
    mine: message.sender_id === myId,
    day: formatDaySeparator(message.created_at, visibleMessages[index - 1]?.created_at),
    quoted: message.reply_to ? replyMap.get(message.reply_to) ?? null : null,
    sticker: message.sticker_id
      ? message._sticker ?? stickerCache[message.sticker_id] ?? null
      : null
  }));

  async function hydrateStickers() {
    const ids = [
      ...new Set(
        messages
          .map((item) => item.sticker_id)
          .filter((id) => id && !stickerCache[id])
      )
    ];
    if (ids.length === 0) return;

    try {
      const rows = await invoke('stickers_by_ids', { ids });
      if (rows?.length) {
        const next = { ...stickerCache };
        for (const sticker of rows) next[sticker.id] = sticker;
        stickerCache = next;
      }
    } catch {
      // Без картинки стикер отрисуется заглушкой — не критично.
    }
  }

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
      hydrateStickers();
    } catch (e) {
      fail(e, 'Не удалось загрузить сообщения');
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

  function fail(errorValue, fallback) {
    const text = humanError(errorValue, fallback);
    error = text;
    toastError(text);
  }

  async function send() {
    const text = draft.trim();
    if (!text || sending) return;

    const replyId = replyTo?.id ?? null;
    draft = '';
    sending = true;
    autoScroll = true;

    const local = {
      id: `local-${Date.now()}`,
      conversation_id: conversation.id,
      sender_id: myId,
      content: text,
      reply_to: replyId,
      created_at: new Date().toISOString(),
      pending: true,
      failed: false
    };

    messages = [...messages, local];
    replyTo = null;

    try {
      const saved = await invoke('send_message', {
        conversationId: conversation.id,
        content: text,
        replyTo: replyId
      });

      messages = messages
        .filter((m) => m.id !== local.id && m.id !== saved.id)
        .concat({ ...saved, pending: false, failed: false });
    } catch (e) {
      messages = messages.map((m) =>
        m.id === local.id ? { ...m, pending: false, failed: true } : m
      );
      fail(e, 'Не удалось отправить сообщение');
    } finally {
      sending = false;
    }
  }

  async function sendSticker(sticker) {
    if (!sticker || sending) return;
    showStickers = false;
    sending = true;
    autoScroll = true;
    const replyId = replyTo?.id ?? null;

    const local = {
      id: `local-sticker-${Date.now()}`,
      conversation_id: conversation.id,
      sender_id: myId,
      content: '',
      sticker_id: sticker.id,
      reply_to: replyId,
      created_at: new Date().toISOString(),
      pending: true,
      failed: false,
      _sticker: sticker
    };

    messages = [...messages, local];
    replyTo = null;

    try {
      const saved = await invoke('send_sticker', {
        conversationId: conversation.id,
        stickerId: sticker.id
      });
      messages = messages
        .filter((m) => m.id !== local.id && m.id !== saved.id)
        .concat({ ...saved, pending: false, failed: false, _sticker: sticker });
      stickerCache = { ...stickerCache, [saved.id]: sticker };
    } catch (e) {
      messages = messages
        .filter((m) => m.id !== local.id)
        .concat({ ...local, pending: false, failed: true });
      fail(e, 'Не удалось отправить стикер');
    } finally {
      sending = false;
    }
  }

  async function sendGif(url) {
    if (!url || sending) return;
    showStickers = false;
    draft = draft.trim() ? `${draft.trim()}\n${url}` : url;
  }

  function insertEmoji(emoji) {
    draft = `${draft}${emoji}`;
  }

  async function addPack(packId) {
    try {
      await invoke('subscribe_sticker_pack', { id: packId });
      toastSuccess('Пак добавлен в «Мои стикеры»');
    } catch (e) {
      fail(e, 'Не удалось добавить пак');
    }
  }

  function reply(message) {
    replyTo = message;
  }

  async function copyMessage(message) {
    try {
      await navigator.clipboard.writeText(message.content ?? '');
      toastSuccess('Скопировано');
    } catch {
      toastError('Буфер обмена недоступен');
    }
  }

  async function openForward(message) {
    forwardMessage = message;
    forwardTarget = '';
    try {
      conversations = await invoke('list_conversations');
    } catch (e) {
      conversations = [];
      fail(e, 'Не удалось загрузить чаты');
    }
  }

  async function forwardNow() {
    if (!forwardMessage || !forwardTarget) return;
    forwardBusy = true;
    try {
      const text = forwardMessage.content ?? '';
      if (forwardMessage.sticker_id) {
        await invoke('send_sticker', {
          conversationId: forwardTarget,
          stickerId: forwardMessage.sticker_id
        });
      } else {
        await invoke('send_message', {
          conversationId: forwardTarget,
          content: text,
          replyTo: null
        });
      }
      toastSuccess('Сообщение переслано');
      forwardMessage = null;
    } catch (e) {
      fail(e, 'Не удалось переслать сообщение');
    } finally {
      forwardBusy = false;
    }
  }

  async function removeMessage(message) {
    const ok = await askConfirm({
      title: 'Удалить сообщение?',
      message: 'Сообщение исчезнет у всех участников чата. Отменить это нельзя.',
      confirmLabel: 'Удалить',
      danger: true
    });
    if (!ok) return;

    try {
      await invoke('delete_message', { messageId: message.id });
      messages = messages.filter((item) => item.id !== message.id);
      toastSuccess('Сообщение удалено');
    } catch (e) {
      fail(e, 'Не удалось удалить сообщение');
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

    const tick = setInterval(() => {
      nowTick = Date.now();
    }, 60000);

    const onCleared = (event) => {
      if (event.detail === conversation.id) load();
    };
    window.addEventListener('cipher:chat-cleared', onCleared);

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

      hydrateStickers();
      autoScroll = true;
    }).then((fn) => {
      unlisten = fn;
    });

    return () => {
      clearInterval(tick);
      window.removeEventListener('cipher:chat-cleared', onCleared);
    };
  });

  onDestroy(() => {
    if (unlisten) unlisten();
  });

  afterUpdate(() => {
    if (autoScroll) scrollToBottom();
  });
</script>

<header class="chat-header">
  <button
    class="chat-avatar-btn"
    on:click={() => peer && (showProfile = true)}
    aria-label="Профиль собеседника"
    disabled={!peer}
  >
    {#if peer?.avatar_url}
      <img class="avatar chat-avatar avatar-img" src={peer.avatar_url} alt="" />
    {:else}
      <span class="avatar chat-avatar">
        {(conversation.display_title || 'Ч').replace(/^@/, '').slice(0, 1).toUpperCase()}
      </span>
    {/if}
  </button>

  <div class="chat-heading">
    <h2>{conversation.display_title || 'Чат'}</h2>
    <p>
      <span class="status-dot" class:offline={!peerOnline && !conversation.is_group}></span>
      {peerStatus}
    </p>
  </div>

  <div class="chat-header-side">
    <span class="tag tag-accent"><Icon name="lock" size={12} />TLS</span>
    {#if peerId}
      <button class="mini-btn" on:click={openReport} title="Пожаловаться на пользователя">
        Жалоба
      </button>
    {/if}
  </div>
</header>

{#if showProfile && peer}
  <!-- svelte-ignore a11y-no-static-element-interactions a11y-click-events-have-key-events -->
  <div class="modal-backdrop" role="presentation" on:click|self={() => (showProfile = false)}>
    <div class="modal profile-modal">
      <div class="settings-head">
        <h2>Профиль</h2>
        <button class="icon-btn" on:click={() => (showProfile = false)} aria-label="Закрыть">
          <Icon name="close" size={17} />
        </button>
      </div>

      <div class="profile-hero">
        {#if peer.avatar_url}
          <img class="avatar avatar-xl avatar-img" src={peer.avatar_url} alt="" />
        {:else}
          <div class="avatar avatar-xl">
            {(peer.display_name || peer.username || '?').slice(0, 1).toUpperCase()}
          </div>
        {/if}
        <div>
          <strong>{peer.display_name || `@${peer.username}`}</strong>
          <span>@{peer.username}</span>
          <div class="settings-tags">
            <span class="tag tag-accent">
              <span class="status-dot" class:offline={!peerOnline}></span>
              {peerOnline ? 'В сети' : peer.status === 'away' ? 'Отошёл' : 'Не в сети'}
            </span>
          </div>
        </div>
      </div>

      <div class="settings-list">
        <div class="settings-row">
          <span>Последняя активность</span>
          <strong>{relativeSeen(peer.last_seen_at) || '—'}</strong>
        </div>
        <div class="settings-row">
          <span>В Cipher Talk с</span>
          <strong>{peer.created_at ? new Date(peer.created_at).toLocaleDateString('ru-RU') : '—'}</strong>
        </div>
      </div>

      <div class="modal-actions">
        {#if peerId}
          <button class="btn btn-ghost" on:click={() => { showProfile = false; openReport(); }}>
            Пожаловаться
          </button>
        {/if}
        <button class="btn btn-primary" on:click={() => (showProfile = false)}>Закрыть</button>
      </div>
    </div>
  </div>
{/if}

{#if showReport}
  <!-- svelte-ignore a11y-no-static-element-interactions a11y-click-events-have-key-events -->
  <div class="modal-backdrop" role="presentation" on:click|self={() => !reportBusy && (showReport = false)}>
    <div class="modal report-modal">
      <div class="settings-head">
        <h2>{reportDone ? 'Жалоба отправлена' : 'Пожаловаться'}</h2>
        <button class="icon-btn" on:click={() => (showReport = false)} aria-label="Закрыть">
          <Icon name="close" size={17} />
        </button>
      </div>

      {#if reportDone}
        <p class="settings-hint">
          Спасибо. Жалоба на @{conversation.display_title || 'пользователя'} попала в очередь
          проверки. Администраторы увидят её в разделе «Жалобы».
        </p>
        <div class="modal-actions">
          <button class="btn btn-primary" on:click={() => (showReport = false)}>Закрыть</button>
        </div>
      {:else}
        <p class="settings-hint">Что не так с пользователем {conversation.display_title || ''}?</p>

        <div class="report-reasons">
          {#each REPORT_REASONS as item}
            <label class="report-reason">
              <input
                type="radio"
                name="report-reason"
                value={item.value}
                bind:group={reportReason}
                disabled={reportBusy}
              />
              <span>{item.label}</span>
            </label>
          {/each}
        </div>

        <div class="field">
          <label for="report-details">Комментарий (необязательно)</label>
          <textarea
            id="report-details"
            bind:value={reportDetails}
            maxlength="2000"
            rows="3"
            placeholder="Что произошло"
            disabled={reportBusy}
          ></textarea>
        </div>

        {#if reportError}<p class="form-error">{reportError}</p>{/if}

        <div class="modal-actions">
          <button class="btn btn-ghost" on:click={() => (showReport = false)} disabled={reportBusy}>
            Отмена
          </button>
          <button class="btn btn-primary" on:click={submitReport} disabled={reportBusy}>
            {reportBusy ? 'Отправляем…' : 'Отправить жалобу'}
          </button>
        </div>
      {/if}
    </div>
  </div>
{/if}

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
    {:else if items.length === 0}
      <div class="empty">
        <div class="empty-inner">
          <h2>Сообщения скрыты</h2>
          <p>В настройках приватности включено автоудаление старых сообщений.</p>
        </div>
      </div>
    {:else}
      {#each items as item (item.message.id)}
        {#if item.day}
          <div class="day-divider"><span>{item.day}</span></div>
        {/if}
        <Message
          message={item.message}
          mine={item.mine}
          sticker={item.sticker}
          quoted={item.quoted}
          on:reply={(event) => reply(event.detail)}
          on:copy={(event) => copyMessage(event.detail)}
          on:forward={(event) => openForward(event.detail)}
          on:delete={(event) => removeMessage(event.detail)}
          on:addpack={(event) => addPack(event.detail)}
        />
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

<div class="composer-wrap">
  {#if replyTo}
    <div class="reply-bar">
      <div class="reply-bar-body">
        <strong>{replyTo.sender_id === myId ? 'Вы' : replyTo.sender_name || 'Собеседник'}</strong>
        <span>{replyTo.sticker_id ? 'Стикер' : replyTo.audio_url ? 'Голосовое' : replyTo.content?.slice(0, 120)}</span>
      </div>
      <button class="icon-btn" on:click={() => (replyTo = null)} aria-label="Отменить ответ">
        <Icon name="close" size={15} />
      </button>
    </div>
  {/if}

  {#if showStickers}
    <StickerPicker
      on:close={() => (showStickers = false)}
      on:emoji={(event) => insertEmoji(event.detail)}
      on:sticker={(event) => sendSticker(event.detail)}
      on:gif={(event) => sendGif(event.detail)}
      on:sharepack={() => (showStickers = false)}
    />
  {/if}

  <div class="composer">
    <button
      class="icon-btn composer-emoji"
      class:active={showStickers}
      on:click={() => (showStickers = !showStickers)}
      aria-label="Эмодзи и стикеры"
      title="Эмодзи и стикеры"
    >
      <Icon name="smile" size={20} />
    </button>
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
</div>

{#if forwardMessage}
  <!-- svelte-ignore a11y-no-static-element-interactions a11y-click-events-have-key-events -->
  <div class="modal-backdrop" role="presentation" on:click|self={() => !forwardBusy && (forwardMessage = null)}>
    <div class="modal">
      <div class="settings-head">
        <h2>Переслать сообщение</h2>
        <button class="icon-btn" on:click={() => (forwardMessage = null)} aria-label="Закрыть">
          <Icon name="close" size={17} />
        </button>
      </div>
      <p class="settings-hint">
        {forwardMessage.sticker_id ? 'Стикер' : forwardMessage.content?.slice(0, 160)}
      </p>
      <div class="field">
        <label for="forward-chat">Куда переслать</label>
        <select id="forward-chat" bind:value={forwardTarget}>
          <option value="">Выберите чат</option>
          {#each conversations as chat}
            <option value={chat.id}>{chat.display_title || 'Чат'}</option>
          {/each}
        </select>
      </div>
      <div class="modal-actions">
        <button class="btn btn-ghost" on:click={() => (forwardMessage = null)} disabled={forwardBusy}>
          Отмена
        </button>
        <button class="btn btn-primary" on:click={forwardNow} disabled={forwardBusy || !forwardTarget}>
          {forwardBusy ? 'Пересылаем…' : 'Переслать'}
        </button>
      </div>
    </div>
  </div>
{/if}
