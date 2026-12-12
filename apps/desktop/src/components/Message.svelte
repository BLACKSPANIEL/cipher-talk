<script>
  // Пузырь сообщения. Свои сообщения справа, чужие — слева.
  // Поддерживает стикеры, GIF-ссылки и карточку пака с кнопкой «Добавить».
  import { createEventDispatcher, onMount } from 'svelte';
  import { formatTime } from '../lib/format.js';
  import Icon from './Icon.svelte';
  import StickerImage from './StickerImage.svelte';

  export let message;
  export let mine = false;
  export let sticker = null;
  export let quoted = null;

  const dispatch = createEventDispatcher();

  let menu = null;

  $: packId = (message.content || '').match(/cipher:\/\/sticker-pack\/([0-9a-f-]{36})/i)?.[1] ?? null;
  $: packName = packId
    ? (message.content.split('\n')[0] || 'Пак стикеров').replace(/^Пак стикеров\s*/i, '').replace(/[«»]/g, '')
    : '';
  $: gifUrl = /^https?:\/\/\S+\.gif(\?\S*)?$/i.test((message.content || '').trim())
    ? message.content.trim()
    : null;
  $: text = packId ? '' : gifUrl ? '' : message.content;

  function openMenu(event) {
    event.preventDefault();
    if (message.pending || message.failed) return;
    menu = { x: event.clientX, y: event.clientY };
  }

  function action(name) {
    menu = null;
    dispatch(name, message);
  }

  function closeMenu(event) {
    if (event?.type === 'scroll') menu = null;
    else if (menu && !event?.target?.closest?.('.context-menu')) menu = null;
  }

  onMount(() => {
    window.addEventListener('click', closeMenu);
    window.addEventListener('scroll', closeMenu, true);
    return () => {
      window.removeEventListener('click', closeMenu);
      window.removeEventListener('scroll', closeMenu, true);
    };
  });
</script>

<div class="message-row" class:mine>
  <div
    class="bubble"
    class:mine
    class:media={Boolean(sticker || gifUrl || packId)}
    title={formatTime(message.created_at)}
    on:contextmenu={openMenu}
    role="presentation"
  >
    {#if !mine && message.sender_name}
      <div class="sender">{message.sender_name}</div>
    {/if}

    {#if quoted}
      <div class="quoted">
        <strong>{quoted.sender_name || (quoted.sender_id === message.sender_id ? 'вы' : 'сообщение')}</strong>
        <span>{quoted.content?.slice(0, 120) || (quoted.sticker_id ? 'Стикер' : '')}</span>
      </div>
    {/if}

    {#if sticker}
      <div class="sticker-bubble">
        <StickerImage {sticker} size={132} />
      </div>
    {:else if gifUrl}
      <img class="gif" src={gifUrl} alt="GIF" loading="lazy" />
    {:else if packId}
      <div class="pack-card">
        <div class="pack-card-icon"><Icon name="layers" size={22} /></div>
        <div class="pack-card-body">
          <strong>Пак стикеров «{packName}»</strong>
          <span>Нажмите «Добавить», чтобы сохранить его в «Мои стикеры».</span>
        </div>
        <button class="btn btn-primary btn-sm" on:click={() => dispatch('addpack', packId)}>
          Добавить
        </button>
      </div>
    {:else}
      <div class="content">{text}</div>
    {/if}

    <div class="meta" class:failed={message.failed}>
      <span>{formatTime(message.created_at)}</span>
      {#if message.pending}
        <span class="meta-state">отправка…</span>
      {:else if message.failed}
        <span class="meta-state">не отправлено</span>
      {:else if mine}
        <span class="meta-check"><Icon name="check" size={11} stroke={2.4} /></span>
      {/if}
      {#if !message.pending && !message.failed}
        <button class="msg-menu-btn" on:click|stopPropagation={openMenu} aria-label="Действия">
          ⋯
        </button>
      {/if}
    </div>
  </div>
</div>

{#if menu}
  <!-- svelte-ignore a11y-no-static-element-interactions a11y-click-events-have-key-events -->
  <div
    class="context-menu"
    style={`left:${Math.min(menu.x, window.innerWidth - 190)}px;top:${Math.min(menu.y, window.innerHeight - 190)}px`}
    role="menu"
    tabindex="-1"
    on:click|stopPropagation
  >
    <button on:click={() => action('reply')}>Ответить</button>
    <button on:click={() => action('copy')}>Копировать</button>
    <button on:click={() => action('forward')}>Переслать</button>
    {#if mine}
      <button class="danger" on:click={() => action('delete')}>Удалить</button>
    {/if}
  </div>
{/if}

<style>
  .message-row {
    display: flex;
    justify-content: flex-start;
    padding: 1px 0;
    animation: bubble-in 0.22s ease-out both;
  }

  .message-row.mine {
    justify-content: flex-end;
  }

  .bubble {
    max-width: min(560px, 76%);
    background: linear-gradient(180deg, #141f29, #111a22);
    border: 1px solid rgba(255, 255, 255, 0.06);
    border-radius: 18px 18px 18px 6px;
    padding: 9px 13px 7px;
    overflow-wrap: anywhere;
    box-shadow: 0 8px 24px rgba(0, 0, 0, 0.12);
    position: relative;
  }

  .bubble.media {
    padding: 6px 6px 4px;
  }

  .bubble.mine {
    background: linear-gradient(180deg, #1a4933, #163b2b);
    border-color: rgba(74, 222, 128, 0.2);
    border-radius: 18px 18px 6px 18px;
  }

  .sender {
    font-size: 11px;
    font-weight: 700;
    color: #86efac;
    margin: 2px 6px 4px;
  }

  .content {
    white-space: pre-wrap;
    line-height: 1.5;
    font-size: 13.5px;
  }

  .quoted {
    display: flex;
    flex-direction: column;
    gap: 2px;
    border-left: 2px solid var(--accent);
    padding: 3px 8px;
    margin-bottom: 6px;
    background: rgba(0, 0, 0, 0.18);
    border-radius: 0 8px 8px 0;
  }

  .quoted strong {
    font-size: 10.5px;
    color: var(--accent);
  }

  .quoted span {
    font-size: 11px;
    color: var(--muted);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    max-width: 380px;
  }

  .sticker-bubble {
    padding: 4px;
  }

  .gif {
    display: block;
    max-width: 320px;
    max-height: 260px;
    border-radius: 13px;
    object-fit: cover;
  }

  .pack-card {
    display: flex;
    gap: 10px;
    align-items: center;
    padding: 10px;
    min-width: min(360px, 62vw);
  }

  .pack-card-icon {
    width: 44px;
    height: 44px;
    border-radius: 13px;
    display: grid;
    place-items: center;
    flex: none;
    background: rgba(74, 222, 128, 0.14);
    color: var(--accent);
  }

  .pack-card-body {
    display: flex;
    flex-direction: column;
    gap: 3px;
    min-width: 0;
    flex: 1;
  }

  .pack-card-body strong {
    font-size: 12.5px;
  }

  .pack-card-body span {
    font-size: 10.5px;
    color: var(--muted);
    line-height: 1.35;
  }

  .meta {
    display: flex;
    justify-content: flex-end;
    align-items: center;
    gap: 6px;
    margin-top: 4px;
    padding: 0 4px;
    font-size: 10px;
    color: rgba(232, 238, 244, 0.38);
  }

  .meta.failed {
    color: #f87171;
  }

  .meta-check {
    display: inline-flex;
    color: rgba(134, 239, 172, 0.75);
  }

  .msg-menu-btn {
    opacity: 0;
    color: inherit;
    font-size: 14px;
    line-height: 1;
    padding: 0 3px;
    transition: opacity 0.12s ease;
  }

  .bubble:hover .msg-menu-btn {
    opacity: 0.8;
  }

  @keyframes bubble-in {
    from {
      opacity: 0;
      transform: translateY(6px) scale(0.99);
    }
    to {
      opacity: 1;
      transform: translateY(0) scale(1);
    }
  }

  @media (prefers-reduced-motion: reduce) {
    .message-row {
      animation: none;
    }
  }
</style>
