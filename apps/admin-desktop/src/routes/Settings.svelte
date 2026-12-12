<script>
  import { onMount } from 'svelte';
  import Icon from '../components/Icon.svelte';
  import Modal from '../components/Modal.svelte';
  import { humanError } from '../lib/errors.js';
  import { formatDateTime } from '../lib/format.js';
  import { insert, remove, rpc, select, update } from '../lib/supabase.js';
  import { askConfirm } from '../stores/confirm.js';
  import { capabilities } from '../stores/session.js';
  import { toastError, toastSuccess } from '../stores/toast.js';

  const kinds = [
    { value: 'info', label: 'Информация' },
    { value: 'maintenance', label: 'Техработы' },
    { value: 'update', label: 'Обновление' },
    { value: 'incident', label: 'Инцидент' }
  ];

  const platforms = [
    { value: 'all', label: 'Все платформы' },
    { value: 'windows', label: 'Windows' },
    { value: 'android', label: 'Android' },
    { value: 'web', label: 'Web' }
  ];

  const severities = [
    { value: 'news', label: 'Новость' },
    { value: 'soft', label: 'Мягкое обновление' },
    { value: 'critical', label: 'Критическое' }
  ];

  let settings = {};
  let announcements = [];
  let loading = true;
  let minVersion = '';
  let downloadUrl = '';
  let savingVersion = false;
  let versionError = '';
  let killing = false;

  let modalOpen = false;
  let editing = null;
  let form = emptyForm();
  let savingAnnouncement = false;
  let formError = '';

  function emptyForm() {
    return {
      title: '',
      body: '',
      kind: 'info',
      platform: 'all',
      severity: 'news',
      target_version: '',
      min_version: '',
      download_url: '',
      is_active: true
    };
  }

  onMount(loadAll);

  async function loadAll() {
    loading = true;
    versionError = '';

    const [settingsResult, announcementsResult] = await Promise.allSettled([
      rpc('admin_settings'),
      select('announcements', 'select=*&order=created_at.desc&limit=100')
    ]);

    if (settingsResult.status === 'fulfilled' && settingsResult.value) {
      settings = settingsResult.value;
    } else {
      try {
        const rows = await select('system_settings', 'select=key,value');
        settings = Object.fromEntries((rows || []).map((row) => [row.key, row.value]));
      } catch (error) {
        settings = {};
        toastError(humanError(error, 'Не удалось загрузить настройки'));
      }
    }

    const updates = settings.updates || {};
    minVersion = updates.min_version || '0.0.0';
    downloadUrl = updates.download_url || '';

    if (announcementsResult.status === 'fulfilled') {
      announcements = Array.isArray(announcementsResult.value) ? announcementsResult.value : [];
    } else {
      toastError(humanError(announcementsResult.reason, 'Не удалось загрузить объявления'));
    }

    loading = false;
  }

  async function saveVersion() {
    versionError = '';
    const cleanMin = minVersion.trim();

    if (!/^\d+(\.\d+){0,3}$/.test(cleanMin)) {
      versionError = 'Укажите версию в формате 1.4.0.';
      return;
    }
    if (downloadUrl.trim() && !/^https?:\/\//i.test(downloadUrl.trim())) {
      versionError = 'Ссылка на загрузку должна начинаться с http:// или https://.';
      return;
    }

    savingVersion = true;
    try {
      const payload = {
        ...(settings.updates || {}),
        min_version: cleanMin,
        download_url: downloadUrl.trim()
      };
      await rpc('admin_set_setting', { p_key: 'updates', p_value: payload });
      toastSuccess('Настройки версии сохранены');
      settings = { ...settings, updates: payload };
    } catch (error) {
      versionError = humanError(error, 'Не удалось сохранить настройки версии');
      toastError(versionError);
    } finally {
      savingVersion = false;
    }
  }

  async function killSwitch() {
    const ok = await askConfirm({
      title: 'Заблокировать версии ниже 1.4.0?',
      message:
        'Клиенты с версией ниже 1.4.0 получат обязательное обновление. Min version станет 1.4.0, ссылка загрузки будет обновлена. Действие попадёт в аудит.',
      confirmLabel: 'Заблокировать версии',
      danger: true
    });
    if (!ok) return;

    killing = true;
    try {
      await rpc('admin_set_setting', {
        p_key: 'updates',
        p_value: {
          min_version: '1.4.0',
          download_url: 'https://cipher-talk-sigma.vercel.app/download/'
        }
      });
      minVersion = '1.4.0';
      downloadUrl = 'https://cipher-talk-sigma.vercel.app/download/';
      settings = {
        ...settings,
        updates: {
          min_version: '1.4.0',
          download_url: 'https://cipher-talk-sigma.vercel.app/download/'
        }
      };
      toastSuccess('Kill switch сработал: минимум 1.4.0');
    } catch (error) {
      toastError(humanError(error, 'Не удалось применить kill switch'));
    } finally {
      killing = false;
    }
  }

  function openNew() {
    editing = null;
    form = emptyForm();
    formError = '';
    modalOpen = true;
  }

  function openEdit(item) {
    editing = item;
    form = {
      title: item.title || '',
      body: item.body || '',
      kind: item.kind || 'info',
      platform: item.platform || 'all',
      severity: item.severity || 'news',
      target_version: item.target_version || '',
      min_version: item.min_version || '',
      download_url: item.download_url || '',
      is_active: item.is_active !== false
    };
    formError = '';
    modalOpen = true;
  }

  function closeForm() {
    if (savingAnnouncement) return;
    modalOpen = false;
    formError = '';
  }

  async function saveAnnouncement() {
    formError = '';

    if (!form.title.trim() || form.title.trim().length > 160) {
      formError = 'Заголовок обязателен (до 160 символов).';
      return;
    }
    if (!form.body.trim() || form.body.trim().length > 8000) {
      formError = 'Текст обязателен (до 8000 символов).';
      return;
    }
    if (form.severity !== 'news' && !form.target_version.trim()) {
      formError = 'Для soft/critical объявления укажите целевую версию.';
      return;
    }
    if (
      form.severity === 'critical' &&
      !$capabilities?.can_critical_announcements
    ) {
      formError = 'Критические объявления доступны только owner/super_admin.';
      return;
    }

    const payload = {
      title: form.title.trim(),
      body: form.body.trim(),
      kind: form.kind,
      platform: form.platform,
      severity: form.severity,
      target_version: form.severity === 'news' ? null : form.target_version.trim(),
      min_version: form.severity === 'news' ? null : form.min_version.trim() || null,
      download_url: form.severity === 'news' ? null : form.download_url.trim() || null,
      is_active: Boolean(form.is_active)
    };

    savingAnnouncement = true;
    try {
      if (editing) {
        await update('announcements', `id=eq.${editing.id}`, payload);
        toastSuccess('Объявление обновлено');
      } else {
        await insert('announcements', payload);
        toastSuccess('Объявление создано');
      }
      modalOpen = false;
      await loadAll();
    } catch (error) {
      formError = humanError(error, 'Не удалось сохранить объявление');
      toastError(formError);
    } finally {
      savingAnnouncement = false;
    }
  }

  async function toggleAnnouncement(item) {
    try {
      await update('announcements', `id=eq.${item.id}`, { is_active: !item.is_active });
      toastSuccess(item.is_active ? 'Объявление выключено' : 'Объявление включено');
      await loadAll();
    } catch (error) {
      toastError(humanError(error, 'Не удалось изменить объявление'));
    }
  }

  async function deleteAnnouncement(item) {
    const ok = await askConfirm({
      title: 'Удалить объявление?',
      message: `«${item.title}» будет удалено без возможности восстановления.`,
      confirmLabel: 'Удалить',
      danger: true
    });
    if (!ok) return;

    try {
      await remove('announcements', `id=eq.${item.id}`);
      toastSuccess('Объявление удалено');
      await loadAll();
    } catch (error) {
      toastError(humanError(error, 'Не удалось удалить объявление'));
    }
  }

  function canEdit(item) {
    if (!$capabilities?.can_manage_announcements) return false;
    if (item.severity === 'critical' && !$capabilities?.can_critical_announcements) return false;
    return true;
  }

  function kindLabel(value) {
    return kinds.find((item) => item.value === value)?.label || value;
  }

  function platformLabel(value) {
    return platforms.find((item) => item.value === value)?.label || value;
  }

  function severityLabel(value) {
    return severities.find((item) => item.value === value)?.label || value;
  }
</script>

{#if loading}
  <div class="glass panel">
    <div class="empty">
      <span class="spinner"></span>
      <p>Загружаем настройки…</p>
    </div>
  </div>
{:else}
  <div class="settings-grid">
    <section class="glass panel">
      <div class="panel-head">
        <div>
          <h2>Версия клиентов</h2>
          <p>Значение `updates` в системных настройках.</p>
        </div>
        <span class="pill">{settings.updates?.min_version || minVersion || '—'}</span>
      </div>

      <label class="field">
        <span>Минимальная версия</span>
        <input bind:value={minVersion} placeholder="1.4.0" disabled={savingVersion || !$capabilities?.can_settings} />
      </label>

      <label class="field">
        <span>Ссылка на загрузку</span>
        <input bind:value={downloadUrl} placeholder="https://…/download/" disabled={savingVersion || !$capabilities?.can_settings} />
      </label>

      {#if versionError}
        <div class="form-error">
          <Icon name="alert" size={16} />
          <span>{versionError}</span>
        </div>
      {/if}

      <div class="panel-actions">
        <button
          class="btn btn-primary"
          type="button"
          on:click={saveVersion}
          disabled={savingVersion || !$capabilities?.can_settings}
        >
          {savingVersion ? 'Сохраняем…' : 'Сохранить версию'}
        </button>
        {#if !$capabilities?.can_settings}
          <span class="muted small-note">Нужен доступ owner/super_admin.</span>
        {/if}
      </div>
    </section>

    <section class="glass panel danger-panel">
      <div class="panel-head">
        <div>
          <h2>Kill switch</h2>
          <p>Принудительное обновление старых клиентов.</p>
        </div>
        <span class="pill pill-danger">опасно</span>
      </div>

      <p class="settings-copy">
        Кнопка выставит <code>min_version = 1.4.0</code> и ссылку
        <code>https://cipher-talk-sigma.vercel.app/download/</code>.
        Клиенты ниже 1.4.0 получат требование обновиться.
      </p>

      <div class="callout">
        <Icon name="shield" size={17} />
        <span>Доступно только owner и super_admin (`can_kill_switch`).</span>
      </div>

      <button
        class="btn btn-danger btn-block"
        type="button"
        on:click={killSwitch}
        disabled={killing || !$capabilities?.can_kill_switch}
      >
        {killing ? 'Применяем…' : 'Заблокировать версии ниже 1.4.0'}
      </button>
    </section>
  </div>

  <section class="glass panel">
    <div class="panel-head">
      <div>
        <h2>Объявления</h2>
        <p>Баннеры и релизные сообщения для клиентов.</p>
      </div>
      <div class="panel-head-actions">
        <span class="pill">{announcements.length}</span>
        <button
          class="btn btn-primary btn-sm"
          type="button"
          on:click={openNew}
          disabled={!$capabilities?.can_manage_announcements}
        >
          <Icon name="plus" size={15} />
          Новое
        </button>
      </div>
    </div>

    {#if announcements.length === 0}
      <div class="empty small">
        <Icon name="reports" size={24} />
        <p>Объявлений пока нет.</p>
      </div>
    {:else}
      <div class="announcement-list">
        {#each announcements as item (item.id)}
          <article class="announcement-row">
            <div class="announcement-main">
              <div class="announcement-title">
                <strong>{item.title}</strong>
                <span class="badge badge-{item.severity}">{severityLabel(item.severity)}</span>
                <span class="badge">{kindLabel(item.kind)}</span>
                <span class="badge">{platformLabel(item.platform)}</span>
                {#if !item.is_active}<span class="badge badge-danger">выкл.</span>{/if}
              </div>
              <p>{item.body}</p>
              <div class="announcement-meta">
                <span>{formatDateTime(item.created_at)}</span>
                {#if item.target_version}<span>target {item.target_version}</span>{/if}
                {#if item.min_version}<span>min {item.min_version}</span>{/if}
              </div>
            </div>
            <div class="row-actions wrap">
              <button
                class="btn btn-ghost btn-xs"
                type="button"
                disabled={!canEdit(item)}
                on:click={() => toggleAnnouncement(item)}
              >{item.is_active ? 'Выключить' : 'Включить'}</button>
              <button class="btn btn-ghost btn-xs" type="button" disabled={!canEdit(item)} on:click={() => openEdit(item)}>
                Изменить
              </button>
              <button
                class="btn btn-danger-ghost btn-xs"
                type="button"
                disabled={!canEdit(item)}
                on:click={() => deleteAnnouncement(item)}
              >Удалить</button>
            </div>
          </article>
        {/each}
      </div>
    {/if}
  </section>
{/if}

{#if modalOpen}
  <Modal
    title={editing ? 'Изменить объявление' : 'Новое объявление'}
    subtitle="Заголовок, текст и параметры показа."
    width="620px"
    onClose={closeForm}
  >
    <div class="form-grid">
      <label class="field span-2">
        <span>Заголовок</span>
        <input bind:value={form.title} maxlength="160" placeholder="Короткий заголовок" disabled={savingAnnouncement} />
      </label>

      <label class="field span-2">
        <span>Текст</span>
        <textarea rows="5" bind:value={form.body} maxlength="8000" placeholder="Текст объявления" disabled={savingAnnouncement}></textarea>
      </label>

      <label class="field">
        <span>Тип</span>
        <select bind:value={form.kind} disabled={savingAnnouncement}>
          {#each kinds as item}<option value={item.value}>{item.label}</option>{/each}
        </select>
      </label>

      <label class="field">
        <span>Платформа</span>
        <select bind:value={form.platform} disabled={savingAnnouncement}>
          {#each platforms as item}<option value={item.value}>{item.label}</option>{/each}
        </select>
      </label>

      <label class="field">
        <span>Важность</span>
        <select bind:value={form.severity} disabled={savingAnnouncement}>
          {#each severities as item}<option value={item.value}>{item.label}</option>{/each}
        </select>
      </label>

      <label class="field checkbox-field">
        <span>Активно</span>
        <label class="check">
          <input type="checkbox" bind:checked={form.is_active} disabled={savingAnnouncement} />
          <span>Показывать клиентам</span>
        </label>
      </label>

      {#if form.severity !== 'news'}
        <label class="field">
          <span>Целевая версия</span>
          <input bind:value={form.target_version} placeholder="1.4.0" disabled={savingAnnouncement} />
        </label>
        <label class="field">
          <span>Минимальная версия</span>
          <input bind:value={form.min_version} placeholder="1.0.0" disabled={savingAnnouncement} />
        </label>
        <label class="field span-2">
          <span>Ссылка на загрузку</span>
          <input bind:value={form.download_url} placeholder="https://…/download/" disabled={savingAnnouncement} />
        </label>
      {/if}
    </div>

    {#if formError}
      <div class="form-error">
        <Icon name="alert" size={16} />
        <span>{formError}</span>
      </div>
    {/if}

    <svelte:fragment slot="footer">
      <button class="btn btn-ghost" type="button" on:click={closeForm} disabled={savingAnnouncement}>Отмена</button>
      <button class="btn btn-primary" type="button" on:click={saveAnnouncement} disabled={savingAnnouncement}>
        {savingAnnouncement ? 'Сохраняем…' : editing ? 'Сохранить' : 'Создать'}
      </button>
    </svelte:fragment>
  </Modal>
{/if}
