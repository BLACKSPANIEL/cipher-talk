<script>
  // Менеджер стикеров: свои паки, официальные, поиск общих.
  // Картинки конвертируются в WebP через Canvas и загружаются в bucket
  // `stickers`; сервер проверяет лимиты и ставит UGC на модерацию.
  import { createEventDispatcher, onMount } from 'svelte';
  import { invoke } from '@tauri-apps/api/core';
  import { profile } from '../stores/auth.js';
  import { humanError } from '../lib/errors.js';
  import { askConfirm } from '../stores/confirm.js';
  import Icon from './Icon.svelte';
  import StickerImage from './StickerImage.svelte';

  const dispatch = createEventDispatcher();

  const TABS = [
    { id: 'my', label: 'Мои паки' },
    { id: 'official', label: 'Официальные' },
    { id: 'general', label: 'Общие' }
  ];

  let tab = 'my';
  let myPacks = [];
  let officialPacks = [];
  let generalPacks = [];
  let loading = true;
  let busy = false;
  let error = null;
  let info = null;

  let notifications = [];
  let showNotifications = true;

  let showCreate = false;
  let newName = '';
  let newCoverFile = null;

  let selectedPack = null;
  let packStickers = [];
  let stickersLoading = false;
  let stickerTitle = '';
  let stickerFile = null;
  let uploading = false;

  let sharePack = null;
  let conversations = [];
  let shareConversation = '';

  let renameValue = '';

  $: isMine = (pack) => pack && pack.author_id && pack.author_id === $profile?.id;

  onMount(async () => {
    await loadAll();
  });

  async function loadAll() {
    loading = true;
    error = null;
    try {
      const [mine, official, general, notes] = await Promise.all([
        invoke('list_my_sticker_packs'),
        invoke('list_official_sticker_packs'),
        invoke('search_sticker_packs', { query: '' }),
        invoke('sticker_notifications').catch(() => [])
      ]);
      myPacks = mine ?? [];
      officialPacks = official ?? [];
      generalPacks = general ?? [];
      notifications = (notes ?? []).filter((item) => !item.is_read);
    } catch (e) {
      error = humanError(e, 'Не удалось загрузить стикеры');
    } finally {
      loading = false;
    }
  }

  async function openPack(pack) {
    selectedPack = pack;
    packStickers = [];
    stickerFile = null;
    stickerTitle = '';
    renameValue = pack.name;
    stickersLoading = true;
    error = null;

    try {
      packStickers = await invoke('list_stickers', {
        packId: pack.id,
        includeAll: true
      });
    } catch (e) {
      error = humanError(e, 'Не удалось загрузить стикеры пака');
    } finally {
      stickersLoading = false;
    }
  }

  function closePack() {
    selectedPack = null;
    packStickers = [];
    stickerFile = null;
    stickerTitle = '';
  }

  async function fileToWebp(file) {
    if (!file.type.startsWith('image/')) {
      throw new Error('Выберите изображение');
    }

    const bitmap = await createImageBitmap(file);
    const max = 512;
    const scale = Math.min(1, max / Math.max(bitmap.width, bitmap.height));
    const width = Math.max(1, Math.round(bitmap.width * scale));
    const height = Math.max(1, Math.round(bitmap.height * scale));
    const canvas = document.createElement('canvas');
    canvas.width = width;
    canvas.height = height;
    const context = canvas.getContext('2d');
    context.drawImage(bitmap, 0, 0, width, height);
    bitmap.close?.();

    let quality = 0.9;
    let blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/webp', quality));
    while (blob && blob.size > 512 * 1024 && quality > 0.4) {
      quality -= 0.1;
      blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/webp', quality));
    }
    if (!blob || blob.size > 512 * 1024) {
      throw new Error('Не удалось сжать картинку до 512 КБ');
    }

    return await new Promise((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(reader.result);
      reader.onerror = () => reject(new Error('Не удалось прочитать файл'));
      reader.readAsDataURL(blob);
    });
  }

  async function createPack() {
    const name = newName.trim();
    if (name.length < 1 || name.length > 50) {
      error = 'Название пака: от 1 до 50 символов';
      return;
    }

    busy = true;
    error = null;
    info = null;
    try {
      let coverUrl = null;
      if (newCoverFile) {
        const data = await fileToWebp(newCoverFile);
        coverUrl = await invoke('upload_sticker_image', { data });
      }
      const pack = await invoke('create_sticker_pack', { name, coverUrl });
      showCreate = false;
      newName = '';
      newCoverFile = null;
      await loadAll();
      info = 'Пак создан и отправлен на проверку';
      openPack({ ...pack, sticker_count: 0, pending_count: 0 });
    } catch (e) {
      error = humanError(e, 'Не удалось создать пак');
    } finally {
      busy = false;
    }
  }

  async function addSticker() {
    if (!selectedPack || !stickerFile) {
      error = 'Выберите картинку стикера';
      return;
    }

    uploading = true;
    error = null;
    info = null;
    try {
      const data = await fileToWebp(stickerFile);
      const imageUrl = await invoke('upload_sticker_image', { data });
      const sticker = await invoke('add_sticker_to_pack', {
        packId: selectedPack.id,
        imageUrl,
        title: stickerTitle.trim() || null
      });
      packStickers = [...packStickers, sticker];
      stickerFile = null;
      stickerTitle = '';
      info = sticker.status === 'pending' ? 'Стикер на модерации' : 'Стикер добавлен';
      await loadAll();
      selectedPack = {
        ...selectedPack,
        sticker_count: selectedPack.sticker_count + 1,
        pending_count: selectedPack.pending_count + (sticker.status === 'pending' ? 1 : 0)
      };
    } catch (e) {
      error = humanError(e, 'Не удалось добавить стикер');
    } finally {
      uploading = false;
    }
  }

  async function savePack() {
    if (!selectedPack) return;
    busy = true;
    error = null;
    try {
      let coverUrl = null;
      if (newCoverFile) {
        const data = await fileToWebp(newCoverFile);
        coverUrl = await invoke('upload_sticker_image', { data });
      }
      const updated = await invoke('update_sticker_pack', {
        id: selectedPack.id,
        name: renameValue.trim() || selectedPack.name,
        coverUrl,
        isPublic: selectedPack.is_public
      });
      selectedPack = { ...selectedPack, ...updated };
      newCoverFile = null;
      info = 'Пак обновлён';
      await loadAll();
    } catch (e) {
      error = humanError(e, 'Не удалось обновить пак');
    } finally {
      busy = false;
    }
  }

  async function deletePack() {
    if (!selectedPack) return;
    const ok = await askConfirm({
      title: 'Удалить пак?',
      message: `Пак «${selectedPack.name}» и все его стикеры будут удалены.`,
      confirmLabel: 'Удалить',
      danger: true
    });
    if (!ok) return;
    busy = true;
    error = null;
    try {
      await invoke('delete_sticker_pack', { id: selectedPack.id });
      closePack();
      info = 'Пак удалён';
      await loadAll();
    } catch (e) {
      error = humanError(e, 'Не удалось удалить пак');
    } finally {
      busy = false;
    }
  }

  async function hidePack() {
    if (!selectedPack) return;
    busy = true;
    error = null;
    try {
      const updated = await invoke('set_sticker_pack_active', {
        id: selectedPack.id,
        active: !selectedPack.is_active
      });
      selectedPack = { ...selectedPack, ...updated };
      info = updated.is_active ? 'Пак снова виден' : 'Пак скрыт';
      await loadAll();
    } catch (e) {
      error = humanError(e, 'Не удалось изменить видимость');
    } finally {
      busy = false;
    }
  }

  async function toggleSubscribe(pack) {
    busy = true;
    error = null;
    try {
      if (pack.is_subscribed) {
        await invoke('unsubscribe_sticker_pack', { id: pack.id });
      } else {
        await invoke('subscribe_sticker_pack', { id: pack.id });
      }
      info = pack.is_subscribed ? 'Пак убран из моих' : 'Пак добавлен в мои';
      await loadAll();
      if (selectedPack?.id === pack.id) {
        selectedPack = { ...selectedPack, is_subscribed: !pack.is_subscribed };
      }
    } catch (e) {
      error = humanError(e, 'Не удалось изменить подписку');
    } finally {
      busy = false;
    }
  }

  async function openShare(pack) {
    sharePack = pack;
    shareConversation = '';
    error = null;
    try {
      conversations = await invoke('list_conversations');
    } catch (e) {
      conversations = [];
      error = humanError(e, 'Не удалось загрузить чаты');
    }
  }

  async function shareNow() {
    if (!sharePack || !shareConversation) return;
    busy = true;
    try {
      await invoke('share_sticker_pack', {
        packId: sharePack.id,
        conversationId: shareConversation
      });
      sharePack = null;
      info = 'Пак отправлен в чат';
    } catch (e) {
      error = humanError(e, 'Не удалось поделиться паком');
    } finally {
      busy = false;
    }
  }

  async function markRead() {
    try {
      await invoke('mark_sticker_notifications_read');
      notifications = [];
      showNotifications = false;
    } catch {
      // не критично
    }
  }

  function statusLabel(status) {
    if (status === 'pending') return 'На модерации';
    if (status === 'rejected') return 'Отклонён';
    return '';
  }

  $: packs = tab === 'my' ? myPacks : tab === 'official' ? officialPacks : generalPacks;
</script>

<!-- svelte-ignore a11y-no-static-element-interactions a11y-click-events-have-key-events -->
<div class="modal-backdrop" role="presentation" on:click|self={() => !busy && dispatch('close')}>
  <div class="modal sticker-manager">
    <div class="settings-head">
      <div>
        <h2>Мои стикеры</h2>
        <p class="settings-hint" style="margin:2px 0 0">Создавайте паки до 20 стикеров. Новые стикеры проверяет модератор.</p>
      </div>
      <button class="icon-btn" on:click={() => dispatch('close')} aria-label="Закрыть">
        <Icon name="close" size={17} />
      </button>
    </div>

    {#if notifications.length > 0 && showNotifications}
      <div class="stickers-notice">
        <div>
          <strong>Уведомления модерации</strong>
          {#each notifications as note}
            <p>{note.message}</p>
          {/each}
        </div>
        <button class="btn btn-ghost btn-sm" on:click={markRead}>Прочитано</button>
      </div>
    {/if}

    {#if error}<p class="form-error">{error}</p>{/if}
    {#if info}<p class="form-info">{info}</p>{/if}

    <div class="sticker-tabs">
      {#each TABS as item}
        <button class="settings-tab" class:active={tab === item.id} on:click={() => (tab = item.id)}>
          {item.label}
        </button>
      {/each}
      <button class="btn btn-primary btn-sm sticker-create-btn" on:click={() => (showCreate = true)}>
        <Icon name="plus" size={14} /> Создать пак
      </button>
    </div>

    {#if loading}
      <div class="sticker-loading"><div class="spinner"></div></div>
    {:else if packs.length === 0}
      <div class="sticker-empty">
        <p>{tab === 'my' ? 'У вас пока нет паков. Создайте первый — он появится после проверки.' : 'Ничего не найдено.'}</p>
      </div>
    {:else}
      <div class="pack-grid">
        {#each packs as pack (pack.id)}
          <button class="pack-card" class:selected={selectedPack?.id === pack.id} on:click={() => openPack(pack)}>
            <div class="pack-cover">
              {#if pack.cover_url}
                <img src={pack.cover_url} alt="" />
              {:else}
                <span class="pack-letter">{(pack.name || '?').slice(0, 1).toUpperCase()}</span>
              {/if}
              {#if pack.is_official}<span class="pack-badge">официальный</span>{/if}
              {#if !pack.is_approved && !pack.is_official}<span class="pack-badge pending">на проверке</span>{/if}
              {#if !pack.is_active}<span class="pack-badge danger">скрыт</span>{/if}
            </div>
            <strong>{pack.name}</strong>
            <small>
              {pack.sticker_count} стикеров
              {#if pack.pending_count > 0}· {pack.pending_count} на проверке{/if}
              {#if pack.author_username}· @{pack.author_username}{/if}
            </small>
          </button>
        {/each}
      </div>
    {/if}
  </div>
</div>

{#if selectedPack}
  <!-- svelte-ignore a11y-no-static-element-interactions a11y-click-events-have-key-events -->
  <div class="modal-backdrop sticker-detail-backdrop" role="presentation" on:click|self={closePack}>
    <div class="modal sticker-detail">
      <div class="settings-head">
        <div>
          <h2>{selectedPack.name}</h2>
          <p class="settings-hint" style="margin:2px 0 0">
            {selectedPack.is_official ? 'Официальный пак' : `Автор: @${selectedPack.author_username || 'вы'}`}
            · {packStickers.length}/20 стикеров
          </p>
        </div>
        <button class="icon-btn" on:click={closePack} aria-label="Закрыть">
          <Icon name="close" size={17} />
        </button>
      </div>

      {#if error}<p class="form-error">{error}</p>{/if}
      {#if info}<p class="form-info">{info}</p>{/if}

      {#if stickersLoading}
        <div class="sticker-loading"><div class="spinner"></div></div>
      {:else if packStickers.length === 0}
        <p class="settings-hint">В паке пока нет стикеров.</p>
      {:else}
        <div class="sticker-grid">
          {#each packStickers as sticker (sticker.id)}
            <div class="sticker-cell" class:pending={sticker.status === 'pending'} class:rejected={sticker.status === 'rejected'}>
              <StickerImage {sticker} size={72} />
              {#if sticker.status !== 'approved'}
                <span class="sticker-status">{statusLabel(sticker.status)}</span>
              {/if}
              {#if sticker.review_note}
                <span class="sticker-note" title={sticker.review_note}>{sticker.review_note}</span>
              {/if}
            </div>
          {/each}
        </div>
      {/if}

      {#if isMine(selectedPack)}
        <div class="sticker-edit">
          <div class="field">
            <label for="pack-rename">Название</label>
            <input id="pack-rename" bind:value={renameValue} maxlength="50" disabled={busy || uploading} />
          </div>
          <div class="field">
            <span class="field-label">Новая обложка</span>
            <label class="btn btn-ghost file-button" for="pack-cover">
              <Icon name="image" size={16} />
              {newCoverFile ? newCoverFile.name.slice(0, 28) : 'Выбор файла'}
            </label>
            <input id="pack-cover" class="hidden-file" type="file" accept="image/*" on:change={(e) => (newCoverFile = e.currentTarget.files?.[0] ?? null)} disabled={busy} />
          </div>
          <div class="sticker-edit-actions">
            <button class="btn btn-ghost btn-sm" on:click={savePack} disabled={busy}>Сохранить</button>
            <button class="btn btn-ghost btn-sm" on:click={() => toggleSubscribe(selectedPack)} disabled={busy}>
              {selectedPack.is_subscribed ? 'Убрать из моих' : 'Добавить в мои'}
            </button>
            <button class="btn btn-ghost btn-sm" on:click={hidePack} disabled={busy}>
              {selectedPack.is_active ? 'Скрыть пак' : 'Показать пак'}
            </button>
            <button class="btn btn-danger btn-sm" on:click={deletePack} disabled={busy}>Удалить</button>
          </div>
        </div>

        <div class="sticker-add">
          <h3>Добавить стикер</h3>
          <p class="settings-hint">PNG, JPEG, GIF или WebP. Клиент сам сконвертирует в WebP до 512 КБ.</p>
          <div class="field">
            <label for="sticker-title">Подпись (необязательно)</label>
            <input id="sticker-title" bind:value={stickerTitle} maxlength="80" placeholder="Например, «привет»" />
          </div>
          <div class="field">
            <span class="field-label">Картинка</span>
            <label class="btn btn-ghost file-button" for="sticker-file">
              <Icon name="image" size={16} />
              {stickerFile ? stickerFile.name.slice(0, 28) : 'Выбор файла'}
            </label>
            <input id="sticker-file" class="hidden-file" type="file" accept="image/*" on:change={(e) => (stickerFile = e.currentTarget.files?.[0] ?? null)} />
          </div>
          <button class="btn btn-primary btn-sm" on:click={addSticker} disabled={uploading || packStickers.length >= 20}>
            {uploading ? 'Загружаем…' : '+ Добавить стикер'}
          </button>
        </div>
      {:else}
        <div class="sticker-edit-actions">
          <button class="btn btn-primary btn-sm" on:click={() => toggleSubscribe(selectedPack)} disabled={busy}>
            {selectedPack.is_subscribed ? 'Убрать из моих' : 'Добавить пак'}
          </button>
          <button class="btn btn-ghost btn-sm" on:click={() => openShare(selectedPack)}>Поделиться в чат</button>
        </div>
      {/if}

      {#if isMine(selectedPack)}
        <button class="btn btn-ghost btn-block btn-sm" on:click={() => openShare(selectedPack)}>Поделиться паком в чат</button>
      {/if}
    </div>
  </div>
{/if}

{#if showCreate}
  <!-- svelte-ignore a11y-no-static-element-interactions a11y-click-events-have-key-events -->
  <div class="modal-backdrop sticker-detail-backdrop" role="presentation" on:click|self={() => !busy && (showCreate = false)}>
    <div class="modal">
      <div class="settings-head">
        <h2>Новый пак</h2>
        <button class="icon-btn" on:click={() => (showCreate = false)} aria-label="Закрыть">
          <Icon name="close" size={17} />
        </button>
      </div>
      <p class="settings-hint">Название до 50 символов. Пак появится в общих после проверки.</p>
      <div class="field">
        <label for="new-pack-name">Название пака</label>
        <input id="new-pack-name" bind:value={newName} maxlength="50" placeholder="Мои реакции" />
      </div>
      <div class="field">
        <span class="field-label">Обложка (необязательно)</span>
        <label class="btn btn-ghost file-button" for="new-pack-cover">
          <Icon name="image" size={16} />
          {newCoverFile ? newCoverFile.name.slice(0, 28) : 'Выбор файла'}
        </label>
        <input id="new-pack-cover" class="hidden-file" type="file" accept="image/*" on:change={(e) => (newCoverFile = e.currentTarget.files?.[0] ?? null)} />
      </div>
      {#if error}<p class="form-error">{error}</p>{/if}
      <div class="modal-actions">
        <button class="btn btn-ghost" on:click={() => (showCreate = false)} disabled={busy}>Отмена</button>
        <button class="btn btn-primary" on:click={createPack} disabled={busy}>
          {busy ? 'Создаём…' : 'Создать'}
        </button>
      </div>
    </div>
  </div>
{/if}

{#if sharePack}
  <!-- svelte-ignore a11y-no-static-element-interactions a11y-click-events-have-key-events -->
  <div class="modal-backdrop sticker-detail-backdrop" role="presentation" on:click|self={() => (sharePack = null)}>
    <div class="modal">
      <div class="settings-head">
        <h2>Поделиться паком</h2>
        <button class="icon-btn" on:click={() => (sharePack = null)} aria-label="Закрыть">
          <Icon name="close" size={17} />
        </button>
      </div>
      <p class="settings-hint">В чат придёт карточка пака с кнопкой «Добавить».</p>
      <div class="field">
        <label for="share-chat">Чат</label>
        <select id="share-chat" bind:value={shareConversation}>
          <option value="">Выберите чат</option>
          {#each conversations as chat}
            <option value={chat.id}>{chat.display_title || 'Чат'}</option>
          {/each}
        </select>
      </div>
      {#if error}<p class="form-error">{error}</p>{/if}
      <div class="modal-actions">
        <button class="btn btn-ghost" on:click={() => (sharePack = null)}>Отмена</button>
        <button class="btn btn-primary" on:click={shareNow} disabled={busy || !shareConversation}>
          {busy ? 'Отправляем…' : 'Отправить'}
        </button>
      </div>
    </div>
  </div>
{/if}

<style>
  .sticker-manager {
    max-width: 820px;
  }

  .sticker-tabs {
    display: flex;
    align-items: center;
    gap: 6px;
    margin: 12px 0 16px;
    flex-wrap: wrap;
  }

  .sticker-create-btn {
    margin-left: auto;
  }

  .pack-grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
    gap: 10px;
  }

  .pack-card {
    display: flex;
    flex-direction: column;
    gap: 5px;
    padding: 10px;
    border-radius: 16px;
    border: 1px solid var(--line);
    background: var(--panel-2);
    color: var(--text);
    text-align: left;
    transition: border-color 0.15s ease, transform 0.12s ease;
  }

  .pack-card:hover {
    border-color: var(--line-strong);
    transform: translateY(-1px);
  }

  .pack-card.selected {
    border-color: var(--accent);
    box-shadow: 0 0 0 1px var(--accent-soft);
  }

  .pack-cover {
    position: relative;
    aspect-ratio: 1;
    border-radius: 12px;
    overflow: hidden;
    display: grid;
    place-items: center;
    background: linear-gradient(145deg, #16252c, #0c1319);
  }

  .pack-cover img {
    width: 100%;
    height: 100%;
    object-fit: cover;
  }

  .pack-letter {
    font-size: 34px;
    font-weight: 800;
    color: var(--accent);
  }

  .pack-badge {
    position: absolute;
    left: 6px;
    top: 6px;
    padding: 2px 6px;
    border-radius: 999px;
    font-size: 9px;
    background: rgba(34, 197, 94, 0.9);
    color: #04110a;
    font-weight: 700;
  }

  .pack-badge.pending {
    background: rgba(250, 204, 21, 0.92);
    color: #1c1400;
  }

  .pack-badge.danger {
    background: rgba(248, 113, 113, 0.92);
    color: #240404;
  }

  .pack-card strong {
    font-size: 13px;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }

  .pack-card small {
    color: var(--muted);
    font-size: 10px;
  }

  .sticker-detail {
    max-width: 700px;
  }

  .sticker-detail-backdrop {
    z-index: 60;
  }

  .sticker-grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(80px, 1fr));
    gap: 8px;
    margin: 12px 0;
  }

  .sticker-cell {
    position: relative;
    display: grid;
    place-items: center;
    padding: 6px;
    border-radius: 14px;
    background: var(--panel-2);
    border: 1px solid var(--line);
  }

  .sticker-cell.pending {
    border-color: rgba(250, 204, 21, 0.5);
  }

  .sticker-cell.rejected {
    border-color: rgba(248, 113, 113, 0.6);
    opacity: 0.75;
  }

  .sticker-status {
    position: absolute;
    bottom: 4px;
    left: 4px;
    right: 4px;
    text-align: center;
    font-size: 8.5px;
    padding: 2px 3px;
    border-radius: 6px;
    background: rgba(0, 0, 0, 0.62);
    color: #fde68a;
  }

  .sticker-note {
    position: absolute;
    top: 3px;
    right: 3px;
    max-width: 28px;
    overflow: hidden;
    white-space: nowrap;
    font-size: 8px;
    color: var(--danger);
  }

  .sticker-edit,
  .sticker-add {
    margin-top: 14px;
    padding-top: 12px;
    border-top: 1px solid var(--line);
  }

  .sticker-edit-actions {
    display: flex;
    gap: 6px;
    flex-wrap: wrap;
    margin-top: 8px;
  }

  .sticker-loading,
  .sticker-empty {
    min-height: 140px;
    display: grid;
    place-items: center;
    color: var(--muted);
    text-align: center;
  }

  .stickers-notice {
    display: flex;
    gap: 10px;
    align-items: flex-start;
    justify-content: space-between;
    padding: 10px 12px;
    border-radius: 12px;
    border: 1px solid rgba(250, 204, 21, 0.35);
    background: rgba(250, 204, 21, 0.08);
    margin-bottom: 10px;
  }

  .stickers-notice p {
    margin: 4px 0 0;
    color: var(--muted);
    font-size: 11.5px;
  }

  select {
    width: 100%;
    padding: 10px 12px;
    border-radius: 10px;
    border: 1px solid var(--line-strong);
    background: var(--panel-2);
    color: var(--text);
  }
</style>
