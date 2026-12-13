<script>
  import { onMount } from 'svelte';
  import Icon from '../components/Icon.svelte';
  import Modal from '../components/Modal.svelte';
  import { humanError } from '../lib/errors.js';
  import { formatDateTime, shortId, userName } from '../lib/format.js';
  import { roleLabel, canActOn } from '../lib/roles.js';
  import { rpc, select, stickerPublicUrl } from '../lib/supabase.js';
  import { askConfirm } from '../stores/confirm.js';
  import { capabilities, session } from '../stores/session.js';
  import { can } from '../stores/roles.js';
  import { toastError, toastSuccess } from '../stores/toast.js';

  let pending = [];
  let packs = [];
  let authors = {};
  let loading = true;
  let view = 'pending';
  let modal = null;
  let reason = '';
  let saving = false;
  let formError = '';

  onMount(loadAll);

  async function loadAll() {
    loading = true;

    const packsResult = await select(
      'sticker_pack_feed',
      'select=*&order=created_at.desc&limit=300'
    ).catch((error) => {
      toastError(humanError(error, 'Не удалось загрузить стикер-паки'));
      return [];
    });

    packs = Array.isArray(packsResult) ? packsResult : [];
    const packMap = Object.fromEntries(packs.map((pack) => [pack.id, pack]));

    let feed = [];
    try {
      feed = await select(
        'sticker_moderation_feed',
        'select=*&status=eq.pending&order=created_at.asc&limit=300'
      );
    } catch {
      try {
        feed = await select(
          'stickers',
          'select=*&status=eq.pending&order=created_at.asc&limit=300'
        );
      } catch (error) {
        toastError(humanError(error, 'Не удалось загрузить стикеры на модерации'));
        feed = [];
      }
    }

    pending = (Array.isArray(feed) ? feed : []).map((item) => {
      const pack = packMap[item.pack_id] || {};
      return {
        ...item,
        pack_name: item.pack_name || pack.name || 'Без пака',
        author_id: item.author_id || pack.author_id || null,
        author_username: item.author_username || pack.author_username || null
      };
    });

    const authorIds = [...new Set(
      [...packs.map((pack) => pack.author_id), ...pending.map((item) => item.author_id)]
        .filter(Boolean)
    )];

    const map = {};
    const chunks = [];
    for (let i = 0; i < authorIds.length; i += 80) chunks.push(authorIds.slice(i, i + 80));

    const profileResults = await Promise.all(
      chunks.map((chunk) =>
        select(
          'profiles',
          `select=id,username,display_name,role,tier,is_banned&id=in.(${chunk.join(',')})&limit=${chunk.length}`
        ).catch(() => [])
      )
    );

    for (const list of profileResults) {
      for (const profile of Array.isArray(list) ? list : []) map[profile.id] = profile;
    }
    authors = map;

    loading = false;
  }

  function authorOf(item) {
    if (!item?.author_id) return null;
    return authors[item.author_id] || { id: item.author_id, username: item.author_username, role: null };
  }

  function canBanAuthor(item) {
    const author = authorOf(item);
    if (!author || !can('can_ban')) return false;
    return canActOn($capabilities?.role, author.role, author.id, $session?.user?.id);
  }

  function openModeration(kind, approve, item) {
    modal = { kind, approve, item };
    reason = '';
    formError = '';
  }

  function closeModal() {
    if (saving) return;
    modal = null;
    reason = '';
    formError = '';
  }

  async function submitModeration() {
    if (!modal) return;
    formError = '';

    const needsReason =
      modal.kind === 'ban' ||
      (modal.kind === 'sticker' && (modal.approve || !modal.approve)) ||
      (modal.kind === 'pack' && !modal.approve);

    if (needsReason && !reason.trim()) {
      formError = modal.kind === 'ban'
        ? 'Укажите причину блокировки автора.'
        : 'Укажите причину решения.';
      return;
    }

    saving = true;
    try {
      if (modal.kind === 'sticker') {
        await rpc('moderate_sticker', {
          p_sticker: modal.item.id,
          p_approve: modal.approve,
          p_reason: reason.trim() || null
        });
        toastSuccess(modal.approve ? 'Стикер одобрен' : 'Стикер отклонён');
      } else if (modal.kind === 'pack') {
        await rpc('moderate_sticker_pack', {
          p_pack: modal.item.id,
          p_approve: modal.approve,
          p_reason: reason.trim() || null
        });
        toastSuccess(modal.approve ? 'Стикер-пак одобрен' : 'Стикер-пак отклонён');
      } else if (modal.kind === 'ban') {
        await rpc('admin_set_ban', {
          p_user: modal.item.author_id,
          p_banned: true,
          p_reason: reason.trim()
        });
        toastSuccess('Автор заблокирован');
      }

      modal = null;
      reason = '';
      await loadAll();
    } catch (error) {
      formError = humanError(error, 'Не удалось выполнить действие');
      toastError(formError);
    } finally {
      saving = false;
    }
  }

  async function toggleOfficial(pack) {
    if (!canToggleOfficial(pack)) return;
    const next = !pack.is_official;
    const ok = await askConfirm({
      title: next ? 'Сделать пак официальным?' : 'Снять статус официального?',
      message: `«${pack.name}» ${next ? 'станет официальным и будет доступен всем.' : 'потеряет официальный статус.'}`,
      confirmLabel: next ? 'Сделать официальным' : 'Снять статус',
      danger: !next
    });
    if (!ok) return;

    try {
      await rpc('set_sticker_pack_official', { p_pack: pack.id, p_official: next });
      toastSuccess(next ? 'Пак помечен как официальный' : 'Официальный статус снят');
      await loadAll();
    } catch (error) {
      toastError(humanError(error, 'Не удалось изменить официальный статус'));
    }
  }

  async function toggleActive(pack) {
    if (!canToggleActive(pack)) return;
    const next = !pack.is_active;
    const ok = await askConfirm({
      title: next ? 'Включить пак?' : 'Скрыть пак?',
      message: next
        ? `«${pack.name}» снова станет доступен пользователям.`
        : `«${pack.name}» будет скрыт из каталога.`,
      confirmLabel: next ? 'Включить' : 'Скрыть',
      danger: !next
    });
    if (!ok) return;

    try {
      await rpc('set_sticker_pack_active', { p_pack: pack.id, p_active: next });
      toastSuccess(next ? 'Пак включён' : 'Пак скрыт');
      await loadAll();
    } catch (error) {
      toastError(humanError(error, 'Не удалось изменить видимость пака'));
    }
  }

  $: weight = $capabilities?.weight || 0;
  $: canModerateStickers = weight >= 40;
  $: canToggleOfficial = (pack) => weight >= 60;
  $: canToggleActive = (pack) => weight >= 40 && (!pack.is_official || weight >= 60);

  $: modalTitle = !modal
    ? ''
    : modal.kind === 'ban'
      ? 'Заблокировать автора'
      : modal.kind === 'sticker'
        ? modal.approve ? 'Одобрить стикер' : 'Отклонить стикер'
        : modal.approve ? 'Одобрить стикер-пак' : 'Отклонить стикер-пак';

  $: needsReason = !modal
    ? false
    : modal.kind === 'ban' ||
      modal.kind === 'sticker' ||
      (modal.kind === 'pack' && !modal.approve);
</script>

<div class="toolbar">
  <div class="segmented">
    <button class="segment" class:active={view === 'pending'} type="button" on:click={() => (view = 'pending')}>
      На модерации <span class="segment-count">{pending.length}</span>
    </button>
    <button class="segment" class:active={view === 'packs'} type="button" on:click={() => (view = 'packs')}>
      Паки <span class="segment-count">{packs.length}</span>
    </button>
  </div>
  <div class="toolbar-meta">
    <span class="pill">weight {weight}</span>
    <button class="icon-btn" type="button" title="Обновить" on:click={loadAll} disabled={loading}>
      <Icon name="refresh" size={16} />
    </button>
  </div>
</div>

{#if !canModerateStickers}
  <div class="notice">
    <Icon name="shield" size={17} />
    <span>Модерация стикеров доступна с роли модератора (weight ≥ 40).</span>
  </div>
{/if}

{#if loading}
  <div class="glass panel">
    <div class="empty">
      <span class="spinner"></span>
      <p>Загружаем стикеры…</p>
    </div>
  </div>
{:else if view === 'pending'}
  {#if pending.length === 0}
    <div class="glass panel">
      <div class="empty">
        <Icon name="stickers" size={30} />
        <p>Очередь модерации пуста.</p>
      </div>
    </div>
  {:else}
    <div class="sticker-grid">
      {#each pending as item (item.id)}
        {@const author = authorOf(item)}
        <article class="glass sticker-card">
          <div class="sticker-preview">
            <img
              src={stickerPublicUrl(item.image_url)}
              alt={item.title || item.code || 'Стикер'}
              loading="lazy"
              on:error={(event) => (event.currentTarget.style.visibility = 'hidden')}
            />
            <span class="sticker-status">pending</span>
          </div>
          <div class="sticker-body">
            <strong>{item.title || item.code || 'Без названия'}</strong>
            <p class="sticker-pack">«{item.pack_name}»</p>
            <p class="sticker-author">
              {author ? `@${author.username || shortId(author.id)}` : 'автор неизвестен'}
              {#if author?.role}· {roleLabel(author.role)}{/if}
            </p>
            <p class="sticker-date">{formatDateTime(item.created_at)}</p>
          </div>
          <div class="sticker-actions">
            <button
              class="btn btn-primary btn-xs"
              type="button"
              disabled={!canModerateStickers}
              on:click={() => openModeration('sticker', true, item)}
            >Одобрить</button>
            <button
              class="btn btn-danger-ghost btn-xs"
              type="button"
              disabled={!canModerateStickers}
              on:click={() => openModeration('sticker', false, item)}
            >Отклонить</button>
            <button
              class="btn btn-ghost btn-xs"
              type="button"
              disabled={!canBanAuthor(item)}
              title={canBanAuthor(item) ? 'Заблокировать автора' : 'Недостаточно прав или автор выше по весу'}
              on:click={() => openModeration('ban', false, item)}
            >Бан автора</button>
          </div>
        </article>
      {/each}
    </div>
  {/if}
{:else}
  <section class="glass panel table-panel">
    {#if packs.length === 0}
      <div class="empty">
        <Icon name="stickers" size={28} />
        <p>Стикер-паков нет.</p>
      </div>
    {:else}
      <div class="table-wrap">
        <table class="data-table packs-table">
          <thead>
            <tr>
              <th>Пак</th>
              <th>Автор</th>
              <th>Статус</th>
              <th>Стикеры</th>
              <th>Создан</th>
              <th class="right">Действия</th>
            </tr>
          </thead>
          <tbody>
            {#each packs as pack (pack.id)}
              {@const author = authorOf(pack)}
              <tr>
                <td>
                  <div class="pack-name">
                    <span class="pack-cover">
                      {#if pack.cover_url}
                        <img src={stickerPublicUrl(pack.cover_url)} alt="" on:error={(event) => (event.currentTarget.style.display = 'none')} />
                      {:else}
                        <Icon name="stickers" size={16} />
                      {/if}
                    </span>
                    <div>
                      <strong>{pack.name}</strong>
                      <span class="cell-note">#{shortId(pack.id)}</span>
                    </div>
                  </div>
                </td>
                <td>
                  {#if author}
                    <strong class="author-name">@{author.username || shortId(author.id)}</strong>
                    {#if author.role}<p class="cell-note">{roleLabel(author.role)}</p>{/if}
                  {:else}
                    <span class="muted">официальный</span>
                  {/if}
                </td>
                <td>
                  <div class="tag-row">
                    <span class="status status-{pack.is_approved ? 'resolved' : 'open'}">
                      {pack.is_approved ? 'Одобрен' : 'На проверке'}
                    </span>
                    {#if pack.is_official}<span class="badge badge-accent">Официальный</span>{/if}
                    {#if !pack.is_active}<span class="badge badge-danger">Скрыт</span>{/if}
                    {#if !pack.is_public}<span class="badge">Приватный</span>{/if}
                  </div>
                </td>
                <td class="muted">
                  {pack.sticker_count ?? 0} всего
                  {#if pack.pending_count}<span class="pending-count">· {pack.pending_count} pending</span>{/if}
                </td>
                <td class="muted nowrap">{formatDateTime(pack.created_at)}</td>
                <td>
                  <div class="row-actions wrap">
                    {#if !pack.is_approved}
                      <button
                        class="btn btn-primary btn-xs"
                        type="button"
                        disabled={!canModerateStickers}
                        on:click={() => openModeration('pack', true, pack)}
                      >Одобрить</button>
                      <button
                        class="btn btn-danger-ghost btn-xs"
                        type="button"
                        disabled={!canModerateStickers}
                        on:click={() => openModeration('pack', false, pack)}
                      >Отклонить</button>
                    {/if}
                    <button
                      class="btn btn-ghost btn-xs"
                      type="button"
                      disabled={!canToggleOfficial(pack)}
                      title={canToggleOfficial(pack) ? 'Переключить официальный статус' : 'Нужен weight ≥ 60'}
                      on:click={() => toggleOfficial(pack)}
                    >{pack.is_official ? 'Снять офиц.' : 'Официальный'}</button>
                    <button
                      class="btn btn-ghost btn-xs"
                      type="button"
                      disabled={!canToggleActive(pack)}
                      title={canToggleActive(pack) ? (pack.is_active ? 'Скрыть пак' : 'Включить пак') : 'Недостаточно прав'}
                      on:click={() => toggleActive(pack)}
                    >{pack.is_active ? 'Скрыть' : 'Включить'}</button>
                    <button
                      class="btn btn-ghost btn-xs"
                      type="button"
                      disabled={!canBanAuthor(pack)}
                      title={canBanAuthor(pack) ? 'Заблокировать автора' : 'Недостаточно прав или автор выше по весу'}
                      on:click={() => openModeration('ban', false, pack)}
                    >Бан автора</button>
                  </div>
                </td>
              </tr>
            {/each}
          </tbody>
        </table>
      </div>
    {/if}
  </section>
{/if}

{#if modal}
  <Modal title={modalTitle} subtitle={modal.kind === 'pack' ? `«${modal.item.name}»` : modal.item.pack_name ? `«${modal.item.pack_name}»` : ''} width="520px" onClose={closeModal}>
    {#if modal.kind === 'ban'}
      <p class="hint-box">
        Автор: <strong>{authorOf(modal.item)?.username || 'неизвестен'}</strong>.
        Блокировка запрещает вход в чаты.
      </p>
    {/if}

    <label class="field">
      <span>Причина{needsReason ? ' (обязательно)' : ' (необязательно)'}</span>
      <textarea
        rows="4"
        bind:value={reason}
        placeholder={modal.kind === 'ban' ? 'Причина блокировки автора' : 'Комментарий для автора и журнала аудита'}
        disabled={saving}
      ></textarea>
    </label>

    {#if formError}
      <div class="form-error">
        <Icon name="alert" size={16} />
        <span>{formError}</span>
      </div>
    {/if}

    <svelte:fragment slot="footer">
      <button class="btn btn-ghost" type="button" on:click={closeModal} disabled={saving}>Отмена</button>
      <button
        class="btn {modal.kind === 'ban' || modal.approve === false ? 'btn-danger' : 'btn-primary'}"
        type="button"
        on:click={submitModeration}
        disabled={saving}
      >
        {saving ? 'Сохраняем…' : modal.kind === 'ban' ? 'Заблокировать' : modal.approve ? 'Одобрить' : 'Отклонить'}
      </button>
    </svelte:fragment>
  </Modal>
{/if}
