<script>
  // Панель ввода: эмодзи, стикеры (UGC) и GIF (Tenor).
  import { createEventDispatcher, onMount } from 'svelte';
  import { invoke } from '@tauri-apps/api/core';
  import { humanError } from '../lib/errors.js';
  import Icon from './Icon.svelte';
  import StickerImage from './StickerImage.svelte';

  const dispatch = createEventDispatcher();

  const TABS = [
    { id: 'emoji', label: 'Эмодзи' },
    { id: 'stickers', label: 'Стикеры' },
    { id: 'gif', label: 'GIF' }
  ];

  const EMOJI = [
    '😀', '😄', '😁', '😆', '😅', '😂', '🤣', '😊',
    '😇', '🙂', '🙃', '😉', '😌', '😍', '🥰', '😘',
    '😗', '😙', '😚', '😋', '😛', '😝', '😜', '🤪',
    '🤨', '🧐', '🤓', '😎', '🥳', '😏', '😒', '😞',
    '😔', '😟', '😕', '🙁', '😣', '😖', '😫', '😩',
    '🥺', '😢', '😭', '😤', '😠', '😡', '🤬', '🤯',
    '😳', '🥵', '🥶', '😱', '😨', '😰', '😥', '😓',
    '🤗', '🤔', '🤭', '🤫', '🤥', '😶', '😐', '😑',
    '👍', '👎', '👌', '✌️', '🤞', '🤟', '🤘', '🤙',
    '👈', '👉', '👆', '👇', '☝️', '✋', '🤚', '🖐️',
    '👋', '🤝', '🙏', '💪', '❤️', '🧡', '💛', '💚',
    '💙', '💜', '🖤', '🤍', '💔', '❣️', '💕', '💞'
  ];

  const TENOR_KEY = import.meta.env.VITE_TENOR_API_KEY || 'LIVDSRZULELA';

  let tab = 'stickers';
  let loading = true;
  let error = null;
  let myPacks = [];
  let officialPacks = [];
  let generalPacks = [];
  let activePack = null;
  let packStickers = [];
  let stickersLoading = false;
  let search = '';
  let searchTimer = null;
  let gifs = [];
  let gifLoading = false;
  let gifQuery = '';

  const myCache = new Map();

  onMount(loadPacks);

  async function loadPacks() {
    loading = true;
    error = null;
    try {
      const [mine, official, general] = await Promise.all([
        invoke('list_my_sticker_packs'),
        invoke('list_official_sticker_packs'),
        invoke('search_sticker_packs', { query: '' })
      ]);
      myPacks = mine ?? [];
      officialPacks = official ?? [];
      generalPacks = general ?? [];
      const first = officialPacks[0] ?? myPacks[0] ?? generalPacks[0] ?? null;
      if (first) await openPack(first);
    } catch (e) {
      error = humanError(e, 'Не удалось загрузить стикеры');
    } finally {
      loading = false;
    }
  }

  async function openPack(pack) {
    activePack = pack;
    stickersLoading = true;
    error = null;
    try {
      if (myCache.has(pack.id)) {
        packStickers = myCache.get(pack.id);
      } else {
        const rows = await invoke('list_stickers', { packId: pack.id, includeAll: false });
        myCache.set(pack.id, rows);
        packStickers = rows;
      }
    } catch (e) {
      error = humanError(e, 'Не удалось загрузить пак');
      packStickers = [];
    } finally {
      stickersLoading = false;
    }
  }

  function pickSticker(sticker) {
    dispatch('sticker', sticker);
  }

  function pickEmoji(emoji) {
    dispatch('emoji', emoji);
  }

  $: visiblePacks = tab === 'stickers' ? officialPacks : [];

  function onSearchInput(value) {
    search = value;
    clearTimeout(searchTimer);
    searchTimer = setTimeout(async () => {
      try {
        generalPacks = await invoke('search_sticker_packs', { query: search });
      } catch (e) {
        error = humanError(e, 'Поиск недоступен');
      }
    }, 350);
  }

  async function searchGifs() {
    const query = gifQuery.trim();
    if (!query) {
      gifs = [];
      return;
    }

    gifLoading = true;
    error = null;
    try {
      const url =
        'https://tenor.googleapis.com/v2/search?q=' +
        encodeURIComponent(query) +
        '&key=' +
        encodeURIComponent(TENOR_KEY) +
        '&limit=24&media_filter=tinygif,gif';
      const response = await fetch(url);
      if (!response.ok) throw new Error('Tenor недоступен');
      const payload = await response.json();
      gifs = (payload.results ?? []).map((item) => ({
        id: item.id,
        preview: item.media_formats?.tinygif?.url ?? item.media_formats?.gif?.url,
        full: item.media_formats?.gif?.url ?? item.media_formats?.tinygif?.url
      }));
    } catch (e) {
      gifs = [];
      error = 'Не удалось загрузить GIF: ' + String(e.message ?? e);
    } finally {
      gifLoading = false;
    }
  }

  function pickGif(gif) {
    dispatch('gif', gif.full);
  }
</script>

<div class="sticker-panel">
  <div class="sticker-panel-head">
    <div class="sticker-tabs">
      {#each TABS as item}
        <button class="settings-tab" class:active={tab === item.id} on:click={() => (tab = item.id)}>
          {item.label}
        </button>
      {/each}
    </div>
    <button class="icon-btn" on:click={() => dispatch('close')} aria-label="Закрыть панель">
      <Icon name="close" size={15} />
    </button>
  </div>

  {#if error}<p class="form-error">{error}</p>{/if}

  {#if tab === 'emoji'}
    <div class="emoji-grid">
      {#each EMOJI as emoji}
        <button class="emoji-btn" on:click={() => pickEmoji(emoji)}>{emoji}</button>
      {/each}
    </div>
  {:else if tab === 'stickers'}
    {#if loading}
      <div class="sticker-panel-loading"><div class="spinner"></div></div>
    {:else}
      <div class="sticker-pack-row">
        {#each [...officialPacks, ...myPacks, ...generalPacks.filter((p) => !myPacks.some((m) => m.id === p.id))] as pack (pack.id)}
          <button
            class="pack-chip"
            class:active={activePack?.id === pack.id}
            title={pack.name}
            on:click={() => openPack(pack)}
          >
            {#if pack.cover_url}
              <img src={pack.cover_url} alt="" />
            {:else}
              <span>{(pack.name || '?').slice(0, 1).toUpperCase()}</span>
            {/if}
          </button>
        {/each}
      </div>

      {#if activePack}
        <div class="active-pack-head">
          <strong>{activePack.name}</strong>
          <span>{activePack.is_official ? 'официальный' : activePack.author_username ? '@' + activePack.author_username : ''}</span>
          <button class="btn btn-ghost btn-sm" on:click={() => dispatch('sharepack', activePack)}>
            Поделиться
          </button>
        </div>
      {/if}

      {#if stickersLoading}
        <div class="sticker-panel-loading"><div class="spinner"></div></div>
      {:else if packStickers.length === 0}
        <div class="sticker-panel-empty">В этом паке пока нет стикеров.</div>
      {:else}
        <div class="sticker-picker-grid">
          {#each packStickers as sticker (sticker.id)}
            <button class="sticker-pick" on:click={() => pickSticker(sticker)} title={sticker.title || ''}>
              <StickerImage {sticker} size={66} />
            </button>
          {/each}
        </div>
      {/if}
    {/if}
  {:else}
    <div class="gif-search">
      <input
        bind:value={gifQuery}
        placeholder="Найти GIF…"
        on:keydown={(e) => e.key === 'Enter' && searchGifs()}
      />
      <button class="btn btn-primary btn-sm" on:click={searchGifs} disabled={gifLoading}>
        {gifLoading ? '…' : 'Найти'}
      </button>
    </div>
    {#if gifLoading}
      <div class="sticker-panel-loading"><div class="spinner"></div></div>
    {:else if gifs.length === 0}
      <div class="sticker-panel-empty">Введите запрос — GIF подгрузятся из Tenor.</div>
    {:else}
      <div class="gif-grid">
        {#each gifs as gif (gif.id)}
          <button class="gif-cell" on:click={() => pickGif(gif)}>
            <img src={gif.preview} alt="" loading="lazy" />
          </button>
        {/each}
      </div>
    {/if}
  {/if}
</div>

<style>
  .sticker-panel {
    flex: none;
    max-height: 330px;
    display: flex;
    flex-direction: column;
    border-top: 1px solid var(--line);
    background: rgba(10, 16, 22, 0.92);
    padding: 10px 16px 14px;
    animation: bubble-in 0.16s ease-out both;
    overflow: hidden;
  }

  .sticker-panel-head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
  }

  .sticker-tabs {
    display: flex;
    gap: 4px;
  }

  .emoji-grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(38px, 1fr));
    gap: 2px;
    overflow-y: auto;
    padding-top: 8px;
  }

  .emoji-btn {
    height: 38px;
    border-radius: 9px;
    font-size: 21px;
    line-height: 1;
    background: transparent;
  }

  .emoji-btn:hover {
    background: var(--panel-3);
  }

  .sticker-pack-row {
    display: flex;
    gap: 6px;
    overflow-x: auto;
    padding: 8px 0;
    flex: none;
  }

  .pack-chip {
    flex: none;
    width: 42px;
    height: 42px;
    border-radius: 12px;
    border: 1px solid var(--line);
    background: var(--panel-2);
    display: grid;
    place-items: center;
    font-weight: 800;
    color: var(--accent);
    overflow: hidden;
  }

  .pack-chip.active {
    border-color: var(--accent);
    box-shadow: 0 0 0 1px var(--accent-soft);
  }

  .pack-chip img {
    width: 100%;
    height: 100%;
    object-fit: cover;
  }

  .active-pack-head {
    display: flex;
    align-items: center;
    gap: 8px;
    font-size: 11px;
    color: var(--muted);
    padding-bottom: 6px;
    flex: none;
  }

  .active-pack-head strong {
    color: var(--text);
    font-size: 12px;
  }

  .active-pack-head .btn {
    margin-left: auto;
  }

  .sticker-picker-grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(70px, 1fr));
    gap: 6px;
    overflow-y: auto;
    padding: 2px 2px 6px;
  }

  .sticker-pick {
    display: grid;
    place-items: center;
    padding: 4px;
    border-radius: 12px;
    background: transparent;
  }

  .sticker-pick:hover {
    background: var(--panel-3);
  }

  .sticker-panel-loading,
  .sticker-panel-empty {
    min-height: 130px;
    display: grid;
    place-items: center;
    text-align: center;
    color: var(--muted);
    font-size: 12px;
  }

  .gif-search {
    display: flex;
    gap: 8px;
    padding: 8px 0;
  }

  .gif-search input {
    flex: 1;
  }

  .gif-grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(120px, 1fr));
    gap: 6px;
    overflow-y: auto;
  }

  .gif-cell {
    aspect-ratio: 1.2;
    border-radius: 10px;
    overflow: hidden;
    background: var(--panel-2);
  }

  .gif-cell img {
    width: 100%;
    height: 100%;
    object-fit: cover;
  }
</style>
