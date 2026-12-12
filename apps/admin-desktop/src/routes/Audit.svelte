<script>
  import { onMount } from 'svelte';
  import Icon from '../components/Icon.svelte';
  import { humanError } from '../lib/errors.js';
  import { formatDateTime, shortId } from '../lib/format.js';
  import { rpc } from '../lib/supabase.js';
  import { toastError } from '../stores/toast.js';

  let entries = [];
  let loading = true;
  let query = '';

  onMount(load);

  async function load() {
    loading = true;
    try {
      const rows = await rpc('admin_audit_feed', { p_limit: 200 });
      entries = Array.isArray(rows) ? rows : [];
    } catch (error) {
      toastError(humanError(error, 'Не удалось загрузить журнал аудита'));
    } finally {
      loading = false;
    }
  }

  $: needle = query.trim().toLowerCase();
  $: filtered = needle
    ? entries.filter((entry) => {
        const haystack = [
          entry.action_label,
          entry.action_type,
          entry.admin_username,
          entry.target_username,
          entry.target_id,
          entry.details
        ]
          .filter(Boolean)
          .join(' ')
          .toLowerCase();
        return haystack.includes(needle);
      })
    : entries;
</script>

<div class="toolbar">
  <div class="search-box">
    <Icon name="search" size={17} />
    <input bind:value={query} placeholder="Поиск по действию, админу или цели" />
  </div>
  <div class="toolbar-meta">
    <span class="pill">{entries.length} записей</span>
    <button class="icon-btn" type="button" title="Обновить" on:click={load} disabled={loading}>
      <Icon name="refresh" size={16} />
    </button>
  </div>
</div>

<section class="glass panel table-panel">
  {#if loading}
    <div class="empty">
      <span class="spinner"></span>
      <p>Загружаем журнал…</p>
    </div>
  {:else if filtered.length === 0}
    <div class="empty">
      <Icon name="audit" size={28} />
      <p>{query ? 'Ничего не найдено.' : 'Записей пока нет.'}</p>
    </div>
  {:else}
    <div class="table-wrap">
      <table class="data-table audit-table">
        <thead>
          <tr>
            <th>Время</th>
            <th>Действие</th>
            <th>Админ</th>
            <th>Цель</th>
            <th>Детали</th>
          </tr>
        </thead>
        <tbody>
          {#each filtered as entry (entry.id)}
            <tr>
              <td class="muted nowrap">{formatDateTime(entry.created_at)}</td>
              <td>
                <strong>{entry.action_label || entry.action_type}</strong>
                <p class="cell-note">{entry.action_type}</p>
              </td>
              <td>{entry.admin_username || 'система'}</td>
              <td>
                {#if entry.target_username}
                  {entry.target_username}
                {:else if entry.target_id}
                  <span class="muted">{entry.target_id.length > 18 ? shortId(entry.target_id, 12) : entry.target_id}</span>
                {:else}
                  <span class="muted">—</span>
                {/if}
              </td>
              <td class="details-cell">{entry.details || '—'}</td>
            </tr>
          {/each}
        </tbody>
      </table>
    </div>
  {/if}
</section>
