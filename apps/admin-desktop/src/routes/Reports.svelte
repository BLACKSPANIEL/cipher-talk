<script>
  import { onMount } from 'svelte';
  import Icon from '../components/Icon.svelte';
  import Modal from '../components/Modal.svelte';
  import { humanError } from '../lib/errors.js';
  import { formatDateTime, shortId, userName } from '../lib/format.js';
  import { update, select } from '../lib/supabase.js';
  import { capabilities } from '../stores/session.js';
  import { toastError, toastSuccess } from '../stores/toast.js';

  let reports = [];
  let profiles = {};
  let loading = true;
  let filter = 'open';
  let selected = null;
  let nextStatus = 'reviewing';
  let resolution = '';
  let saving = false;
  let formError = '';

  const reasonLabels = {
    spam: 'Спам',
    abuse: 'Оскорбления',
    fraud: 'Мошенничество',
    other: 'Другое'
  };

  const statusLabels = {
    open: 'Открыта',
    reviewing: 'На проверке',
    resolved: 'Решена',
    dismissed: 'Отклонена'
  };

  const filters = [
    { id: 'open', label: 'Открытые' },
    { id: 'reviewing', label: 'На проверке' },
    { id: 'resolved', label: 'Решённые' },
    { id: 'dismissed', label: 'Отклонённые' },
    { id: 'all', label: 'Все' }
  ];

  onMount(loadReports);

  async function loadReports() {
    loading = true;
    try {
      const rows = await select('user_reports', 'select=*&order=created_at.desc&limit=200');
      reports = Array.isArray(rows) ? rows : [];

      const ids = [...new Set(
        reports.flatMap((report) => [report.reporter_id, report.reported_id]).filter(Boolean)
      )];

      if (ids.length) {
        const map = {};
        const chunks = [];
        for (let i = 0; i < ids.length; i += 80) chunks.push(ids.slice(i, i + 80));

        const results = await Promise.all(
          chunks.map((chunk) =>
            select(
              'profiles',
              `select=id,username,display_name&id=in.(${chunk.join(',')})&limit=${chunk.length}`
            ).catch(() => [])
          )
        );

        for (const list of results) {
          for (const profile of Array.isArray(list) ? list : []) map[profile.id] = profile;
        }
        profiles = map;
      } else {
        profiles = {};
      }
    } catch (error) {
      toastError(humanError(error, 'Не удалось загрузить жалобы'));
    } finally {
      loading = false;
    }
  }

  function openReport(report) {
    selected = report;
    nextStatus = report.status === 'open' ? 'reviewing' : report.status;
    resolution = report.resolution || '';
    formError = '';
  }

  function closeReport() {
    if (saving) return;
    selected = null;
    formError = '';
  }

  async function saveReport() {
    if (!selected) return;
    formError = '';

    if ((nextStatus === 'resolved' || nextStatus === 'dismissed') && !resolution.trim()) {
      formError = 'Для закрытия жалобы укажите решение.';
      return;
    }

    saving = true;
    try {
      await update('user_reports', `id=eq.${selected.id}`, {
        status: nextStatus,
        resolution: resolution.trim() || null
      });
      toastSuccess('Статус жалобы обновлён');
      selected = null;
      await loadReports();
    } catch (error) {
      formError = humanError(error, 'Не удалось обновить жалобу');
      toastError(formError);
    } finally {
      saving = false;
    }
  }

  function profile(id) {
    return profiles[id] || { id, username: null, display_name: null };
  }

  $: counts = reports.reduce(
    (acc, report) => {
      acc[report.status] = (acc[report.status] || 0) + 1;
      return acc;
    },
    { open: 0, reviewing: 0, resolved: 0, dismissed: 0 }
  );

  $: filtered = filter === 'all' ? reports : reports.filter((report) => report.status === filter);
</script>

<div class="toolbar">
  <div class="segmented">
    {#each filters as item}
      <button
        class="segment"
        class:active={filter === item.id}
        type="button"
        on:click={() => (filter = item.id)}
      >
        {item.label}
        {#if item.id !== 'all'}
          <span class="segment-count">{counts[item.id] || 0}</span>
        {/if}
      </button>
    {/each}
  </div>
  <div class="toolbar-meta">
    <span class="pill">{reports.length} всего</span>
    <button class="icon-btn" type="button" title="Обновить" on:click={loadReports} disabled={loading}>
      <Icon name="refresh" size={16} />
    </button>
  </div>
</div>

{#if !$capabilities?.can_manage_reports}
  <div class="notice">
    <Icon name="shield" size={17} />
    <span>Ваша роль может просматривать жалобы, но не менять их статус.</span>
  </div>
{/if}

<section class="glass panel table-panel">
  {#if loading}
    <div class="empty">
      <span class="spinner"></span>
      <p>Загружаем жалобы…</p>
    </div>
  {:else if filtered.length === 0}
    <div class="empty">
      <Icon name="reports" size={28} />
      <p>Жалоб в этой категории нет.</p>
    </div>
  {:else}
    <div class="table-wrap">
      <table class="data-table reports-table">
        <thead>
          <tr>
            <th>Создана</th>
            <th>Кто → на кого</th>
            <th>Причина</th>
            <th>Статус</th>
            <th>Детали / решение</th>
            <th class="right">Действие</th>
          </tr>
        </thead>
        <tbody>
          {#each filtered as report (report.id)}
            <tr>
              <td class="muted nowrap">{formatDateTime(report.created_at)}</td>
              <td>
                <div class="report-people">
                  <strong>{userName(profile(report.reporter_id))}</strong>
                  <span class="arrow">→</span>
                  <strong>{userName(profile(report.reported_id))}</strong>
                </div>
                <p class="cell-note">#{shortId(report.id)}</p>
              </td>
              <td><span class="badge">{reasonLabels[report.reason] || report.reason}</span></td>
              <td>
                <span class="status status-{report.status}">{statusLabels[report.status] || report.status}</span>
              </td>
              <td class="details-cell">
                {#if report.details}<p>{report.details}</p>{/if}
                {#if report.resolution}<p class="resolution">Решение: {report.resolution}</p>{/if}
                {#if !report.details && !report.resolution}<span class="muted">—</span>{/if}
              </td>
              <td>
                <div class="row-actions">
                  <button
                    class="btn btn-ghost btn-xs"
                    type="button"
                    disabled={!$capabilities?.can_manage_reports}
                    on:click={() => openReport(report)}
                  >Разобрать</button>
                </div>
              </td>
            </tr>
          {/each}
        </tbody>
      </table>
    </div>
  {/if}
</section>

{#if selected}
  <Modal
    title="Разбор жалобы"
    subtitle={`${userName(profile(selected.reporter_id))} → ${userName(profile(selected.reported_id))} · #${shortId(selected.id)}`}
    width="560px"
    onClose={closeReport}
  >
    <div class="report-summary">
      <div>
        <span>Причина</span>
        <strong>{reasonLabels[selected.reason] || selected.reason}</strong>
      </div>
      <div>
        <span>Создана</span>
        <strong>{formatDateTime(selected.created_at)}</strong>
      </div>
      <div>
        <span>Текущий статус</span>
        <strong>{statusLabels[selected.status] || selected.status}</strong>
      </div>
    </div>

    {#if selected.details}
      <div class="quote-box">{selected.details}</div>
    {/if}

    <label class="field">
      <span>Новый статус</span>
      <select bind:value={nextStatus} disabled={saving}>
        <option value="open">Открыта</option>
        <option value="reviewing">На проверке</option>
        <option value="resolved">Решена</option>
        <option value="dismissed">Отклонена</option>
      </select>
    </label>

    <label class="field">
      <span>Решение{nextStatus === 'resolved' || nextStatus === 'dismissed' ? ' (обязательно)' : ' (необязательно)'}</span>
      <textarea
        rows="4"
        bind:value={resolution}
        placeholder="Что проверено и какое решение принято"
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
      <button class="btn btn-ghost" type="button" on:click={closeReport} disabled={saving}>Отмена</button>
      <button class="btn btn-primary" type="button" on:click={saveReport} disabled={saving}>
        {saving ? 'Сохраняем…' : 'Сохранить'}
      </button>
    </svelte:fragment>
  </Modal>
{/if}
