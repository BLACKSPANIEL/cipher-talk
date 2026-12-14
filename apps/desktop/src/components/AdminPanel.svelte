<script>
  // Панель администрирования: обзор, объявления и обновления, пользователи,
  // жалобы, системные настройки и журнал аудита.
  //
  // Все операции идут через Tauri-команды, а реальные права проверяет
  // PostgreSQL через RLS и security definer RPC. Фронтенд лишь скрывает UI.
  import { createEventDispatcher, onMount } from 'svelte';
  import { invoke } from '@tauri-apps/api/core';
  import { profile } from '../stores/auth.js';
  import { loadAnnouncements } from '../stores/announcements.js';
  import { checkForUpdates } from '../stores/updates.js';
  import { humanError } from '../lib/errors.js';
  import { portal } from '../lib/portal.js';
  import { askConfirm } from '../stores/confirm.js';
  import Icon from './Icon.svelte';
  import StickerImage from './StickerImage.svelte';
  import TicketDetail from './TicketDetail.svelte';

  const dispatch = createEventDispatcher();

  const SEVERITIES = [
    { value: 'news', label: 'Новость' },
    { value: 'soft', label: 'Обновление (Soft)' },
    { value: 'critical', label: 'Обновление (Critical)' }
  ];
  const PLATFORMS = [
    { value: 'all', label: 'Все платформы' },
    { value: 'windows', label: 'Windows' },
    { value: 'android', label: 'Android' },
    { value: 'web', label: 'Web' }
  ];
  const TIERS = ['free', 'plus', 'elite'];
  const TIER_LABEL = { free: 'Базовый', plus: 'Расширенный', elite: 'Полный' };
  // Канонические роли. owner назначается только передачей владения.
  const ROLE_WEIGHT = {
    owner: 100,
    super_admin: 80,
    admin: 60,
    moderator: 40,
    helper: 20,
    user: 0
  };
  const ROLE_LABEL = {
    owner: 'Владелец',
    super_admin: 'Гл. админ',
    admin: 'Админ',
    moderator: 'Модератор',
    helper: 'Помощник',
    user: 'User'
  };
  const ASSIGNABLE_ROLES = ['super_admin', 'admin', 'moderator', 'helper', 'user'];

  const REPORT_REASON_LABEL = {
    spam: 'Спам и реклама',
    abuse: 'Оскорбления и угрозы',
    fraud: 'Мошенничество',
    other: 'Другое'
  };
  const REPORT_STATUS_LABEL = {
    open: 'Открыта',
    reviewing: 'В работе',
    resolved: 'Решена',
    dismissed: 'Отклонена'
  };
  const REPORT_FILTERS = [
    { value: 'active', label: 'Активные' },
    { value: 'resolved', label: 'Решённые' },
    { value: 'dismissed', label: 'Отклонённые' },
    { value: 'all', label: 'Все' }
  ];

  const ACTION_LABEL = {
    kill_switch: 'Kill switch',
    setting_changed: 'Изменение настройки',
    user_banned: 'Бан пользователя',
    user_unbanned: 'Разбан пользователя',
    user_muted: 'Мут пользователя',
    user_unmuted: 'Снятие мута',
    user_warned: 'Предупреждение',
    user_blocked: 'Блокировка',
    user_unblocked: 'Разблокировка',
    role_changed: 'Смена роли',
    tier_changed: 'Смена уровня',
    owner_transferred: 'Передача owner',
    announcement_created: 'Объявление создано',
    announcement_updated: 'Объявление изменено',
    announcement_deleted: 'Объявление удалено',
    report_reviewed: 'Разбор жалобы',
    session_revoked: 'Сессия завершена',
    sessions_revoked_all: 'Завершены другие сессии'
  };
  const AUDIT_ACTIONS = Object.keys(ACTION_LABEL);

  function roleWeight(role) {
    return ROLE_WEIGHT[role] ?? 0;
  }

  function roleOf(user) {
    return user.role ?? (user.is_admin ? 'admin' : 'user');
  }

  function presence(user) {
    if (user.status === 'away') return 'Отошёл';
    const seen = user.last_seen_at ? Date.parse(user.last_seen_at) : 0;
    if (!seen) return user.status === 'offline' ? 'Не в сети' : 'В сети';
    return Date.now() - seen < 2 * 60 * 1000 ? 'В сети' : 'Не в сети';
  }

  function isMuted(user) {
    return Boolean(user.muted_until && Date.parse(user.muted_until) > Date.now());
  }

  let caps = null;
  $: actorRole = caps?.role ?? $profile?.role ?? 'user';
  $: actorWeight = caps?.weight ?? roleWeight(actorRole);
  $: canModerate = Boolean(caps?.can_ban || caps?.can_mute || caps?.can_warn);
  $: canSettings = Boolean(caps?.can_settings);
  $: canAnnouncements = Boolean(caps?.can_manage_announcements);
  $: canCritical = Boolean(caps?.can_critical_announcements);

  // Правило сервера: действовать можно только над тем, чей вес ниже.
  function above(user) {
    return Boolean(caps) && actorWeight > roleWeight(roleOf(user));
  }

  function canChangeRole(user) {
    return Boolean(caps?.can_change_roles) && user.id !== $profile?.id && above(user) && roleOf(user) !== 'owner';
  }

  function canChangeTier(user) {
    return (
      Boolean(caps?.can_manage_users) &&
      user.id !== $profile?.id &&
      above(user) &&
      roleOf(user) !== 'owner'
    );
  }

  function canModerateUser(user) {
    return (
      Boolean(caps?.can_ban || caps?.can_mute || caps?.can_warn) &&
      user.id !== $profile?.id &&
      above(user) &&
      roleOf(user) !== 'owner'
    );
  }

  function roleTitle(user) {
    if (!caps) return 'Права ещё загружаются';
    if (user.id === $profile?.id) return 'Свою роль менять нельзя';
    if (roleOf(user) === 'owner') return 'Owner меняется только передачей владения';
    if (!caps.can_change_roles) return 'Недостаточно прав: нужен админ или выше';
    if (!above(user)) return 'Нельзя менять роль равного или старшего по весу';
    return 'Сменить роль';
  }

  function tierTitle(user) {
    if (!caps) return 'Права ещё загружаются';
    if (user.id === $profile?.id) return 'Свой уровень менять нельзя';
    if (roleOf(user) === 'owner') return 'Уровень owner не меняется';
    if (!caps.can_manage_users) return 'Недостаточно прав: нужен админ или выше';
    if (!above(user)) return 'Нельзя менять уровень равного или старшего по весу';
    return 'Изменить уровень';
  }

  function moderateTitle(user) {
    if (!caps) return 'Права ещё загружаются';
    if (user.id === $profile?.id) return 'На себя действия не применяются';
    if (roleOf(user) === 'owner') return 'Owner неприкосновенен';
    if (!above(user)) return 'Нельзя действовать против равного или старшего по весу';
    return '';
  }

  let tab = 'overview';
  let metrics = null;
  let notices = [];
  let users = [];
  let reports = [];
  let reportFilter = 'active';
  let reportNotes = {};
  let loading = true;
  let busy = false;
  let error = null;
  let info = null;

  let userSearch = '';
  let settings = null;
  let settingsBusy = false;
  let stopWordsText = '';
  let auditFeed = [];
  let auditAction = '';
  let auditAdmin = '';
  let auditFrom = '';
  let auditTo = '';
  let auditBusy = false;

  let editingId = null;
  let form = emptyForm();

  let stickerPacks = [];
  let stickerQueue = [];
  let stickerBusy = false;
  let rejectReason = {};

  // Поддержка.
  let tickets = [];
  let ticketFilter = 'all';
  let selectedTicket = null;
  let ticketBusy = false;

  // Кастомные роли (только owner).
  let customRoles = [];
  let roleUsers = [];
  let roleUserId = '';
  let roleForm = {
    name: '',
    weight: 20,
    color: '#22c55e',
    assignedRoleId: '',
    permissions: {
      can_ban: false,
      can_delete_messages: false,
      can_create_stickers: false,
      can_audit: false,
      can_support: false
    }
  };
  let rolesBusy = false;

  function emptyForm() {
    return {
      title: '',
      body: '',
      kind: 'info',
      severity: 'news',
      platform: 'all',
      target_version: '',
      min_version: '',
      download_url: '',
      is_active: true,
      starts_at: '',
      ends_at: ''
    };
  }

  onMount(refreshAll);

  async function refreshAll() {
    loading = true;
    error = null;
    try {
      caps = await invoke('admin_capabilities');
      const [m, n, u, r] = await Promise.all([
        invoke('admin_metrics'),
        invoke('list_announcements'),
        invoke('admin_list_users'),
        invoke('list_reports')
      ]);
      metrics = m;
      notices = n ?? [];
      users = u ?? [];
      reports = r ?? [];
    } catch (e) {
      error = humanError(e);
    } finally {
      loading = false;
    }
  }

  function tabAllowed(next) {
    // Пока права грузятся, доступен безопасный раздел «Обзор».
    if (!caps) return next === 'overview';
    if (next === 'roles') return (caps.weight ?? roleWeight(actorRole)) >= 100;
    if (next === 'support') return (caps.weight ?? roleWeight(actorRole)) >= 20;
    if (next === 'settings') return caps.can_settings;
    if (next === 'audit') return caps.can_view_audit;
    return caps.can_view_admin;
  }

  function tabTitle(next) {
    if (!caps) return 'Права ещё загружаются';
    if (tabAllowed(next)) return '';
    if (next === 'settings') return 'Доступно владельцу и главному админу';
    return 'Недостаточно прав';
  }

  async function switchTab(next) {
    if (!tabAllowed(next)) return;
    tab = next;
    info = null;
    error = null;
    try {
      if (next === 'overview') metrics = await invoke('admin_metrics');
      if (next === 'announcements') {
        notices = await invoke('list_announcements');
        await loadAnnouncements();
      }
      if (next === 'users') users = await invoke('admin_list_users');
      if (next === 'reports') reports = await invoke('list_reports');
      if (next === 'stickers') await loadStickers();
      if (next === 'support') await loadTickets();
      if (next === 'roles') await loadRoles();
      if (next === 'settings') await loadSettings();
      if (next === 'audit') await loadAudit();
    } catch (e) {
      error = humanError(e);
    }
  }

  async function loadAudit() {
    auditBusy = true;
    error = null;
    try {
      auditFeed = await invoke('admin_audit_feed', {
        limit: 300,
        action: auditAction || null,
        admin: auditAdmin || null,
        from: auditFrom ? `${auditFrom}T00:00:00` : null,
        to: auditTo ? `${auditTo}T23:59:59` : null
      });
    } catch (e) {
      error = humanError(e);
    } finally {
      auditBusy = false;
    }
  }

  async function resetAuditFilters() {
    auditAction = '';
    auditAdmin = '';
    auditFrom = '';
    auditTo = '';
    await loadAudit();
  }

  function startCreate() {
    editingId = null;
    form = emptyForm();
    info = null;
    error = null;
  }

  function startEdit(item) {
    editingId = item.id;
    form = {
      title: item.title,
      body: item.body,
      kind: item.kind,
      severity: item.severity ?? 'news',
      platform: item.platform ?? 'all',
      target_version: item.target_version ?? '',
      min_version: item.min_version ?? '',
      download_url: item.download_url ?? '',
      is_active: item.is_active,
      starts_at: toLocalInput(item.starts_at),
      ends_at: toLocalInput(item.ends_at)
    };
    info = null;
    error = null;
  }

  function onSeverityChange() {
    if (form.severity === 'critical') form.kind = 'incident';
    else if (form.severity === 'soft') form.kind = 'update';
    else form.kind = 'info';
  }

  async function saveNotice() {
    if (!canAnnouncements) {
      error = 'Объявления доступны администратору и выше';
      return;
    }
    if (!form.title.trim() || !form.body.trim()) {
      error = 'Заполните заголовок и текст объявления';
      return;
    }
    if (form.severity === 'critical' && !canCritical) {
      error = 'Критическое объявление может опубликовать главный админ или владелец';
      return;
    }
    if (form.severity !== 'news' && !form.target_version.trim()) {
      error = 'Для обновления укажите версию, которую нужно установить';
      return;
    }

    busy = true;
    error = null;
    info = null;
    try {
      const cleanBody = form.body
        .trim()
        // Критический экран блокирует клиент: в тексте не может быть фразы
        // «обновление необязательное».
        .replace(/Обновление необязательное[^.]*\.\s*/gi, '');

      await invoke('save_announcement', {
        id: editingId,
        title: form.title.trim(),
        body: cleanBody,
        kind: form.kind,
        isActive: form.is_active,
        startsAt: toIso(form.starts_at),
        endsAt: toIso(form.ends_at),
        severity: form.severity,
        targetVersion: form.target_version.trim() || null,
        minVersion: form.min_version.trim() || null,
        downloadUrl: form.download_url.trim() || null,
        platform: form.platform
      });
      editingId = null;
      form = emptyForm();
      notices = await invoke('list_announcements');
      await loadAnnouncements();
      await checkForUpdates().catch(() => {});
      info = 'Объявление сохранено';
    } catch (e) {
      error = humanError(e);
    } finally {
      busy = false;
    }
  }

  async function toggleNotice(item) {
    error = null;
    info = null;
    try {
      await invoke('save_announcement', {
        id: item.id,
        title: item.title,
        body: item.body,
        kind: item.kind,
        isActive: !item.is_active,
        startsAt: item.starts_at,
        endsAt: item.ends_at,
        severity: item.severity ?? 'news',
        targetVersion: item.target_version,
        minVersion: item.min_version,
        downloadUrl: item.download_url,
        platform: item.platform ?? 'all'
      });
      notices = await invoke('list_announcements');
      await loadAnnouncements();
      info = item.is_active ? 'Объявление выключено' : 'Объявление включено';
    } catch (e) {
      error = humanError(e);
    }
  }

  async function removeNotice(item) {
    const ok = await askConfirm({
      title: 'Удалить объявление?',
      message: `«${item.title}» исчезнет у всех клиентов.`,
      confirmLabel: 'Удалить',
      danger: true
    });
    if (!ok) return;
    error = null;
    info = null;
    try {
      await invoke('delete_announcement', { id: item.id });
      if (editingId === item.id) {
        editingId = null;
        form = emptyForm();
      }
      notices = await invoke('list_announcements');
      await loadAnnouncements();
      info = 'Объявление удалено';
    } catch (e) {
      error = humanError(e);
    }
  }

  async function killSwitch() {
    if (!caps?.can_kill_switch) return;
    const ok = await askConfirm({
      title: 'Включить kill switch?',
      message:
        'Все клиенты ниже минимальной версии будут заблокированы экраном обновления. Продолжить?',
      confirmLabel: 'Включить',
      danger: true
    });
    if (!ok) return;
    busy = true;
    error = null;
    info = null;
    try {
      const result = await invoke('admin_kill_switch', { version: null });
      notices = await invoke('list_announcements');
      await loadAnnouncements();
      await checkForUpdates().catch(() => {});
      info = `Kill switch включён. Минимальная версия: ${result?.min_version ?? '—'}`;
    } catch (e) {
      error = humanError(e);
    } finally {
      busy = false;
    }
  }

  async function updateTier(user, tier) {
    if (!canChangeTier(user)) return;
    error = null;
    info = null;
    try {
      const updated = await invoke('admin_set_tier', { id: user.id, tier });
      users = users.map((item) => (item.id === updated.id ? updated : item));
      info = `Уровень @${updated.username ?? user.id}: ${TIER_LABEL[updated.tier] ?? updated.tier}`;
    } catch (e) {
      error = humanError(e);
      await refreshUsers();
    }
  }

  async function updateRole(user, role) {
    if (!canChangeRole(user)) {
      error = roleTitle(user);
      return;
    }
    error = null;
    info = null;
    try {
      const updated = await invoke('admin_set_role', { id: user.id, role });
      users = users.map((item) => (item.id === updated.id ? updated : item));
      info = `@${updated.username ?? user.id}: роль ${ROLE_LABEL[role] ?? role}`;
    } catch (e) {
      error = humanError(e);
      await refreshUsers();
    }
  }

  async function warnUser(user) {
    if (!canModerateUser(user)) {
      error = moderateTitle(user) || 'Недостаточно прав';
      return;
    }
    const reason = prompt(`Причина предупреждения @${user.username ?? user.id}:`);
    if (reason === null) return;
    if (!reason.trim()) {
      error = 'Укажите причину предупреждения';
      return;
    }
    busy = true;
    error = null;
    info = null;
    try {
      await invoke('admin_warn_user', { id: user.id, reason: reason.trim() });
      info = `@${user.username ?? user.id}: выдано предупреждение`;
    } catch (e) {
      error = humanError(e);
    } finally {
      busy = false;
    }
  }

  async function transferOwner(user) {
    if (!caps?.can_transfer_owner || user.id === $profile?.id) return;
    const phrase = prompt(
      `Передать владение @${user.username ?? user.id}? Введите username получателя для подтверждения.`
    );
    if (phrase === null) return;
    if (phrase.trim() !== (user.username ?? '')) {
      error = 'Подтверждение не совпало: введите username получателя';
      return;
    }
    busy = true;
    error = null;
    info = null;
    try {
      await invoke('admin_transfer_owner', { id: user.id, confirm: phrase.trim() });
      users = await invoke('admin_list_users');
      caps = await invoke('admin_capabilities');
      info = `Владение передано @${user.username ?? user.id}`;
    } catch (e) {
      error = humanError(e);
    } finally {
      busy = false;
    }
  }

  async function refreshUsers() {
    try {
      users = await invoke('admin_list_users');
    } catch {
      // Если список тоже недоступен, оставляем текущее состояние.
    }
  }

  async function setBan(user, banned) {
    if (!caps?.can_ban) {
      error = 'Бан доступен администратору и выше';
      return;
    }
    if (!canModerateUser(user)) {
      error = moderateTitle(user) || 'Недостаточно прав для этого пользователя';
      return;
    }
    let reason = null;
    if (banned) {
      reason = prompt(`Причина бана @${user.username ?? user.id}:`, user.ban_reason ?? '');
      if (reason === null) return;
    }
    busy = true;
    error = null;
    info = null;
    try {
      const updated = await invoke('admin_set_ban', {
        id: user.id,
        banned,
        reason
      });
      users = users.map((item) => (item.id === updated.id ? updated : item));
      info = banned ? 'Пользователь забанен' : 'Пользователь разбанен';
    } catch (e) {
      error = humanError(e);
    } finally {
      busy = false;
    }
  }

  async function setMute(user, minutes) {
    if (!caps?.can_mute) {
      error = 'Мут доступен модератору и выше';
      return;
    }
    if (!canModerateUser(user)) {
      error = moderateTitle(user) || 'Недостаточно прав для этого пользователя';
      return;
    }
    let reason = null;
    if (minutes !== 0) {
      reason = prompt(`Причина мута @${user.username ?? user.id}:`, user.mute_reason ?? '');
      if (reason === null) return;
    }
    busy = true;
    error = null;
    info = null;
    try {
      const updated = await invoke('admin_set_mute', {
        id: user.id,
        minutes,
        reason
      });
      users = users.map((item) => (item.id === updated.id ? updated : item));
      info =
        minutes === 0
          ? 'Мут снят'
          : minutes < 0
            ? 'Выдан бессрочный мут'
            : `Выдан мут на ${minutes === 60 ? '1 час' : '24 часа'}`;
    } catch (e) {
      error = humanError(e);
    } finally {
      busy = false;
    }
  }

  async function loadSettings() {
    settingsBusy = true;
    try {
      const stored = (await invoke('admin_settings')) ?? {};
      settings = {
        features: { calls: false, file_uploads: true, registration: true, ...(stored.features ?? {}) },
        limits: { max_file_mb: 25, messages_per_minute: 30, ...(stored.limits ?? {}) },
        maintenance: { enabled: false, message: '', ...(stored.maintenance ?? {}) },
        stop_words: { words: [], ...(stored.stop_words ?? {}) },
        updates: { min_version: '0.0.0', download_url: '', ...(stored.updates ?? {}) }
      };
      stopWordsText = (settings.stop_words.words ?? []).join(', ');
    } catch (e) {
      error = humanError(e);
    } finally {
      settingsBusy = false;
    }
  }

  async function saveSetting(key) {
    settingsBusy = true;
    error = null;
    info = null;
    try {
      let value;
      if (key === 'features') {
        value = {
          calls: Boolean(settings.features?.calls),
          file_uploads: Boolean(settings.features?.file_uploads),
          registration: Boolean(settings.features?.registration)
        };
      } else if (key === 'limits') {
        value = {
          max_file_mb: Number(settings.limits?.max_file_mb) || 0,
          messages_per_minute: Number(settings.limits?.messages_per_minute) || 0
        };
      } else if (key === 'maintenance') {
        value = {
          enabled: Boolean(settings.maintenance?.enabled),
          message: settings.maintenance?.message ?? ''
        };
      } else if (key === 'stop_words') {
        value = {
          words: stopWordsText
            .split(/[\n,]+/)
            .map((word) => word.trim())
            .filter(Boolean)
        };
      } else if (key === 'updates') {
        value = {
          min_version: settings.updates?.min_version?.trim() || '0.0.0',
          download_url:
            settings.updates?.download_url?.trim() ||
            'https://cipher-talk-sigma.vercel.app/download/'
        };
      }

      const saved = await invoke('admin_set_setting', { key, value });
      settings = { ...settings, [key]: saved };
      if (key === 'stop_words') stopWordsText = (saved?.words ?? []).join(', ');
      await checkForUpdates().catch(() => {});
      info = 'Настройка сохранена';
    } catch (e) {
      error = humanError(e);
    } finally {
      settingsBusy = false;
    }
  }

  async function loadStickers() {
    stickerBusy = true;
    error = null;
    try {
      const [packs, queue] = await Promise.all([
        invoke('list_admin_sticker_packs'),
        invoke('list_sticker_moderation')
      ]);
      stickerPacks = packs ?? [];
      stickerQueue = queue ?? [];
    } catch (e) {
      error = humanError(e, 'Не удалось загрузить стикеры');
    } finally {
      stickerBusy = false;
    }
  }

  async function approveSticker(sticker) {
    stickerBusy = true;
    try {
      await invoke('moderate_sticker', { id: sticker.id, approve: true, reason: null });
      stickerQueue = stickerQueue.filter((item) => item.id !== sticker.id);
      stickerPacks = await invoke('list_admin_sticker_packs');
      info = 'Стикер одобрен';
    } catch (e) {
      error = humanError(e, 'Не удалось одобрить стикер');
    } finally {
      stickerBusy = false;
    }
  }

  async function rejectSticker(sticker) {
    const reason = (rejectReason[sticker.id] ?? '').trim();
    if (!reason) {
      error = 'Укажите причину отклонения — автор увидит её в «Моих стикерах»';
      return;
    }
    stickerBusy = true;
    try {
      await invoke('moderate_sticker', { id: sticker.id, approve: false, reason });
      stickerQueue = stickerQueue.filter((item) => item.id !== sticker.id);
      stickerPacks = await invoke('list_admin_sticker_packs');
      info = 'Стикер отклонён';
    } catch (e) {
      error = humanError(e, 'Не удалось отклонить стикер');
    } finally {
      stickerBusy = false;
    }
  }

  async function banStickerAuthor(sticker) {
    const ok = await askConfirm({
      title: 'Забанить автора?',
      message: `@${sticker.author_username ?? 'автор'} потеряет доступ к отправке сообщений.`,
      confirmLabel: 'Забанить',
      danger: true
    });
    if (!ok) return;
    stickerBusy = true;
    try {
      await invoke('ban_sticker_author', {
        stickerId: sticker.id,
        reason: 'Нарушение правил в стикерах'
      });
      await invoke('moderate_sticker', {
        id: sticker.id,
        approve: false,
        reason: 'Автор забанен'
      });
      stickerQueue = stickerQueue.filter((item) => item.id !== sticker.id);
      users = await invoke('admin_list_users');
      info = 'Автор забанен, стикер отклонён';
    } catch (e) {
      error = humanError(e, 'Не удалось забанить автора');
    } finally {
      stickerBusy = false;
    }
  }

  async function moderatePack(pack, approve) {
    const reason = approve
      ? null
      : (rejectReason[pack.id] ?? '').trim() ||
        (await prompt(`Причина отклонения пака «${pack.name}»:`) ?? '');
    if (!approve && !reason) return;

    stickerBusy = true;
    try {
      await invoke('moderate_sticker_pack', { id: pack.id, approve, reason });
      stickerPacks = await invoke('list_admin_sticker_packs');
      info = approve ? 'Пак одобрен' : 'Пак отклонён';
    } catch (e) {
      error = humanError(e, 'Не удалось изменить статус пака');
    } finally {
      stickerBusy = false;
    }
  }

  async function togglePackOfficial(pack) {
    stickerBusy = true;
    try {
      await invoke('set_sticker_pack_official', {
        id: pack.id,
        official: !pack.is_official
      });
      stickerPacks = await invoke('list_admin_sticker_packs');
      info = pack.is_official ? 'Пак больше не официальный' : 'Пак помечен официальным';
    } catch (e) {
      error = humanError(e, 'Не удалось изменить официальность');
    } finally {
      stickerBusy = false;
    }
  }

  async function togglePackActive(pack) {
    stickerBusy = true;
    try {
      await invoke('set_sticker_pack_active', { id: pack.id, active: !pack.is_active });
      stickerPacks = await invoke('list_admin_sticker_packs');
      info = pack.is_active ? 'Пак скрыт' : 'Пак снова виден';
    } catch (e) {
      error = humanError(e, 'Не удалось скрыть пак');
    } finally {
      stickerBusy = false;
    }
  }

  async function lockOlderThan140() {
    const ok = await askConfirm({
      title: 'Заблокировать версии ниже 1.4.0?',
      message:
        'Клиенты 1.0.x–1.3.x получат блокирующий экран обновления. Действие обратимо в поле «Минимальная версия».',
      confirmLabel: 'Заблокировать',
      danger: true
    });
    if (!ok) return;
    settingsBusy = true;
    try {
      const saved = await invoke('admin_set_setting', {
        key: 'updates',
        value: {
          min_version: '1.4.0',
          download_url:
            settings?.updates?.download_url || 'https://cipher-talk-sigma.vercel.app/download/'
        }
      });
      settings = { ...settings, updates: saved };
      info = 'Минимальная версия поднята до 1.4.0';
    } catch (e) {
      error = humanError(e, 'Не удалось обновить минимальную версию');
    } finally {
      settingsBusy = false;
    }
  }

  function toIso(value) {
    if (!value) return null;
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? null : date.toISOString();
  }

  $: activeReports = reports.filter((item) =>
    ['open', 'reviewing'].includes(item.status)
  );

  $: canReviewReports = Boolean(caps?.can_manage_reports);

  $: visibleReports = reports.filter((item) => {
    if (reportFilter === 'all') return true;
    if (reportFilter === 'active') return ['open', 'reviewing'].includes(item.status);
    return item.status === reportFilter;
  });

  $: filteredUsers = userSearch.trim()
    ? users.filter((user) => {
        const needle = userSearch.trim().toLowerCase();
        return (
          (user.username ?? '').toLowerCase().includes(needle) ||
          (user.display_name ?? '').toLowerCase().includes(needle) ||
          user.id.toLowerCase().includes(needle)
        );
      })
    : users;

  async function setReportStatus(item, status, note = null) {
    busy = true;
    error = null;
    info = null;

    try {
      const resolution = (note ?? reportNotes[item.id] ?? '').trim();
      await invoke('update_report', {
        id: item.id,
        status,
        resolution: resolution || null
      });
      reports = await invoke('list_reports');
      info = `Жалоба на @${item.reported?.username ?? item.reported_id}: ${
        REPORT_STATUS_LABEL[status] ?? status
      }`;
    } catch (e) {
      error = humanError(e);
    } finally {
      busy = false;
    }
  }

  function reportUser(report) {
    return users.find((item) => item.id === report.reported_id) ?? null;
  }

  function canSanction(report, kind) {
    const target = reportUser(report);
    if (!target) return false;
    if (kind === 'ban') return Boolean(caps?.can_ban) && canModerateUser(target);
    return Boolean(caps?.can_mute) && canModerateUser(target);
  }

  function sanctionTitle(report, kind) {
    const target = reportUser(report);
    if (!caps) return 'Права ещё загружаются';
    if (!target) return 'Пользователь не найден в списке';
    if (kind === 'ban' && !caps.can_ban) return 'Бан доступен администратору и выше';
    if (kind === 'mute' && !caps.can_mute) return 'Мут доступен модератору и выше';
    return moderateTitle(target);
  }

  async function sanction(report, kind) {
    if (!canSanction(report, kind)) {
      error = sanctionTitle(report, kind) || 'Недостаточно прав';
      return;
    }
    const label = kind === 'ban' ? 'забанить' : 'выдать мут на 24 часа';
    const reason = prompt(`Причина, чтобы ${label} @${reportTarget(report)}:`);
    if (reason === null) return;

    busy = true;
    error = null;
    info = null;
    try {
      if (kind === 'ban') {
        await invoke('admin_set_ban', {
          id: report.reported_id,
          banned: true,
          reason
        });
      } else {
        await invoke('admin_set_mute', {
          id: report.reported_id,
          minutes: 1440,
          reason
        });
      }

      await invoke('update_report', {
        id: report.id,
        status: 'resolved',
        resolution: reason
          ? `${kind === 'ban' ? 'Бан' : 'Мут 24 ч'}: ${reason}`
          : kind === 'ban'
            ? 'Бан'
            : 'Мут 24 ч'
      });
      reports = await invoke('list_reports');
      users = await invoke('admin_list_users');
      info = kind === 'ban' ? 'Пользователь забанен, жалоба решена' : 'Выдан мут, жалоба решена';
    } catch (e) {
      error = humanError(e);
    } finally {
      busy = false;
    }
  }

  function reportTarget(report) {
    return report.reported?.display_name ?? report.reported?.username ?? report.reported_id.slice(0, 8);
  }

  function reportAuthor(report) {
    return report.reporter?.display_name ?? report.reporter?.username ?? report.reporter_id.slice(0, 8);
  }

  function toLocalInput(iso) {
    if (!iso) return '';
    const date = new Date(iso);
    if (Number.isNaN(date.getTime())) return '';
    const pad = (n) => String(n).padStart(2, '0');
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(
      date.getHours()
    )}:${pad(date.getMinutes())}`;
  }

  function formatDate(value) {
    if (!value) return '';
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) return '';
    return date.toLocaleString('ru-RU', {
      day: '2-digit',
      month: 'short',
      hour: '2-digit',
      minute: '2-digit'
    });
  }

  function auditMeta(entry) {
    const meta = entry.metadata ?? {};
    return Object.entries(meta)
      .filter(([, value]) => value !== null && value !== undefined && value !== '')
      .map(([key, value]) =>
        `${key}: ${typeof value === 'object' ? JSON.stringify(value) : value}`
      )
      .join(' · ');
  }

  async function loadTickets() {
    ticketBusy = true;
    try {
      tickets = await invoke('admin_support_tickets', {
        status: ticketFilter === 'all' ? null : ticketFilter
      });
    } catch (e) {
      error = humanError(e, 'Не удалось загрузить обращения');
    } finally {
      ticketBusy = false;
    }
  }

  async function onTicketUpdated(updated) {
    tickets = tickets.map((item) => (item.id === updated.id ? updated : item));
    await loadTickets();
  }

  async function loadRoles() {
    rolesBusy = true;
    try {
      const [roles, users] = await Promise.all([
        invoke('admin_custom_roles'),
        invoke('admin_list_users')
      ]);
      customRoles = roles ?? [];
      roleUsers = users ?? [];
    } catch (e) {
      error = humanError(e, 'Не удалось загрузить роли');
    } finally {
      rolesBusy = false;
    }
  }

  async function createRole() {
    if (roleForm.name.trim().length < 2) {
      error = 'Укажите название роли (от 2 символов).';
      return;
    }
    rolesBusy = true;
    error = null;
    try {
      await invoke('admin_create_custom_role', {
        name: roleForm.name.trim(),
        weight: Number(roleForm.weight),
        color: roleForm.color,
        permissions: roleForm.permissions
      });
      roleForm = {
        name: '',
        weight: 20,
        color: '#22c55e',
        assignedRoleId: roleForm.assignedRoleId,
        permissions: {
          can_ban: false,
          can_delete_messages: false,
          can_create_stickers: false,
          can_audit: false,
          can_support: false
        }
      };
      info = 'Роль создана';
      await loadRoles();
    } catch (e) {
      error = humanError(e, 'Не удалось создать роль');
    } finally {
      rolesBusy = false;
    }
  }

  async function assignRole() {
    if (!roleUserId || !roleForm.assignedRoleId) {
      error = 'Выберите пользователя и роль.';
      return;
    }
    rolesBusy = true;
    error = null;
    try {
      await invoke('admin_assign_custom_role', {
        userId: roleUserId,
        roleId: roleForm.assignedRoleId
      });
      info = 'Роль назначена';
      await loadRoles();
    } catch (e) {
      error = humanError(e, 'Не удалось назначить роль');
    } finally {
      rolesBusy = false;
    }
  }

  async function deleteRole(role) {
    const ok = await askConfirm({
      title: `Удалить роль «${role.name}»?`,
      message: 'Роль будет отвязана от пользователей. Действие попадёт в аудит.',
      confirmLabel: 'Удалить',
      danger: true
    });
    if (!ok) return;
    rolesBusy = true;
    try {
      await invoke('admin_delete_custom_role', { roleId: role.id });
      info = 'Роль удалена';
      await loadRoles();
    } catch (e) {
      error = humanError(e, 'Не удалось удалить роль');
    } finally {
      rolesBusy = false;
    }
  }

  function shortId(id) {
    return id ? id.slice(0, 8) : '';
  }
</script>

<!-- Модалка рендерится через портал: backdrop-filter родителя не должен
     перехватывать клики по вкладкам и кнопкам. -->
<div class="admin-portal" use:portal>
<div class="modal-backdrop" role="presentation">
  <button class="modal-dismiss" aria-label="Закрыть панель" on:click={() => dispatch('close')}></button>
  <div class="modal admin-modal">
    <div class="settings-head">
      <div>
        <h2>Администрирование</h2>
        <p class="admin-sub">Обновления, пользователи, жалобы и настройки</p>
      </div>
      <button class="icon-btn" on:click={() => dispatch('close')} aria-label="Закрыть">
        <Icon name="close" size={17} />
      </button>
    </div>

    <div class="admin-tabs">
      <button
        class:active={tab === 'overview'}
        on:click={() => switchTab('overview')}
        disabled={!tabAllowed('overview')}
        title={tabTitle('overview')}
      >
        <Icon name="info" size={15} />
        Обзор
      </button>
      <button
        class:active={tab === 'announcements'}
        on:click={() => switchTab('announcements')}
        disabled={!tabAllowed('announcements')}
        title={tabTitle('announcements')}
      >
        <Icon name="message" size={15} />
        Объявления
      </button>
      <button
        class:active={tab === 'users'}
        on:click={() => switchTab('users')}
        disabled={!tabAllowed('users')}
        title={tabTitle('users')}
      >
        <Icon name="user" size={15} />
        Пользователи
      </button>
      <button
        class:active={tab === 'reports'}
        on:click={() => switchTab('reports')}
        disabled={!tabAllowed('reports')}
        title={tabTitle('reports')}
      >
        <Icon name="alert" size={15} />
        Жалобы
        {#if activeReports.length > 0}
          <span class="tab-badge">{activeReports.length}</span>
        {/if}
      </button>
      <button
        class:active={tab === 'stickers'}
        on:click={() => switchTab('stickers')}
        disabled={!tabAllowed('stickers')}
        title={tabTitle('stickers')}
      >
        <Icon name="layers" size={15} />
        Стикеры
        {#if stickerQueue.length > 0}
          <span class="tab-badge">{stickerQueue.length}</span>
        {/if}
      </button>
      <button
        class:active={tab === 'support'}
        on:click={() => switchTab('support')}
        disabled={!tabAllowed('support')}
        title={tabTitle('support')}
      >
        <Icon name="message" size={15} />
        Поддержка
      </button>
      {#if tabAllowed('roles')}
        <button
          class:active={tab === 'roles'}
          on:click={() => switchTab('roles')}
          disabled={!tabAllowed('roles')}
          title={tabTitle('roles')}
        >
          <Icon name="shield" size={15} />
          Роли
        </button>
      {/if}
      <button
        class:active={tab === 'settings'}
        on:click={() => switchTab('settings')}
        disabled={!tabAllowed('settings')}
        title={tabTitle('settings')}
      >
        <Icon name="settings" size={15} />
        Настройки
      </button>
      <button
        class:active={tab === 'audit'}
        on:click={() => switchTab('audit')}
        disabled={!tabAllowed('audit')}
        title={tabTitle('audit')}
      >
        <Icon name="shield" size={15} />
        Аудит
      </button>
    </div>

    {#if error}<p class="form-error">{error}</p>{/if}
    {#if info}<p class="form-info">{info}</p>{/if}

    {#if loading}
      <div class="admin-loading"><div class="spinner"></div></div>
    {:else if tab === 'overview'}
      <div class="metric-grid">
        <div class="metric-card">
          <span>Пользователи</span>
          <strong>{metrics?.users ?? 0}</strong>
        </div>
        <div class="metric-card">
          <span>Активные сессии</span>
          <strong>{metrics?.active_sessions ?? 0}</strong>
        </div>
        <div class="metric-card">
          <span>Сообщения за 24 ч</span>
          <strong>{metrics?.messages_24h ?? 0}</strong>
        </div>
        <div class="metric-card">
          <span>Новые за 24 ч</span>
          <strong>{metrics?.new_users_24h ?? 0}</strong>
        </div>
        <div class="metric-card">
          <span>Открытые жалобы</span>
          <strong>{metrics?.open_reports ?? 0}</strong>
        </div>
        <div class="metric-card">
          <span>Администрация</span>
          <strong>{metrics?.staff ?? 0}</strong>
        </div>
      </div>

      <div class="notice" style="margin-top:16px">
        <Icon name="shield" size={17} />
        <p>
          Доступ проверяется на сервере по весам ролей: владелец 100, гл. админ 80,
          админ 60, модератор 40, помощник 20, пользователь 0. Действовать можно
          только против роли с меньшим весом. Owner получает полный доступ по
          умолчанию; журнал аудита неизменяем.
        </p>
      </div>

      {#if metrics?.activity?.length}
        <section class="admin-list" style="margin-top:16px">
          <h3>Активность за 24 часа</h3>
          <div class="activity-bars">
            {#each metrics.activity as point}
              {@const max = Math.max(...metrics.activity.map((item) => item.count), 1)}
              <div class="activity-bar" title={`${formatDate(point.hour)} · ${point.count}`}>
                <span style={`height:${Math.max(4, (point.count / max) * 100)}%`}></span>
              </div>
            {/each}
          </div>
        </section>
      {/if}

    {:else if tab === 'announcements'}
      <div class="admin-split">
        <section class="admin-form">
          <h3>{editingId ? 'Редактировать объявление' : 'Новое объявление'}</h3>

          {#if !canAnnouncements}
            <p class="settings-hint">Только просмотр: публиковать объявления может администратор и выше.</p>
          {/if}

          <div class="field">
            <label for="notice-title">Заголовок</label>
            <input id="notice-title" bind:value={form.title} maxlength="160" disabled={busy || !canAnnouncements} />
          </div>

          <div class="field">
            <label for="notice-body">Текст</label>
            <textarea id="notice-body" bind:value={form.body} rows="4" maxlength="8000" disabled={busy || !canAnnouncements}></textarea>
          </div>

          <div class="admin-row">
            <div class="field">
              <span class="field-label">Тип</span>
              <select
                bind:value={form.severity}
                on:change={onSeverityChange}
                disabled={busy || !canAnnouncements}
              >
                {#each SEVERITIES as item}
                  <option
                    value={item.value}
                    disabled={item.value === 'critical' && !canCritical}
                  >
                    {item.label}{item.value === 'critical' && !canCritical ? ' — нет прав' : ''}
                  </option>
                {/each}
              </select>
            </div>

            <div class="field">
              <span class="field-label">Платформа</span>
              <select bind:value={form.platform} disabled={busy || !canAnnouncements}>
                {#each PLATFORMS as item}
                  <option value={item.value}>{item.label}</option>
                {/each}
              </select>
            </div>
          </div>

          {#if form.severity !== 'news'}
            <div class="admin-row">
              <div class="field">
                <label for="notice-target">Версия для установки</label>
                <input
                  id="notice-target"
                  bind:value={form.target_version}
                  placeholder="1.0.2"
                  disabled={busy}
                />
              </div>
              <div class="field">
                <label for="notice-min">Минимальная версия</label>
                <input
                  id="notice-min"
                  bind:value={form.min_version}
                  placeholder="1.0.2"
                  disabled={busy}
                />
              </div>
            </div>

            <div class="field">
              <label for="notice-download">Ссылка на загрузку</label>
              <input
                id="notice-download"
                bind:value={form.download_url}
                placeholder="https://cipher-talk-sigma.vercel.app/download/"
                disabled={busy}
              />
            </div>
          {/if}

          <div class="admin-row">
            <div class="field">
              <label for="notice-start">Начало</label>
              <input id="notice-start" type="datetime-local" bind:value={form.starts_at} disabled={busy} />
            </div>
            <div class="field">
              <label for="notice-end">Конец (необязательно)</label>
              <input id="notice-end" type="datetime-local" bind:value={form.ends_at} disabled={busy} />
            </div>
          </div>

          <label class="switch-field">
            <input type="checkbox" bind:checked={form.is_active} disabled={busy} />
            <span>Активно</span>
          </label>

          <div class="admin-form-actions">
            {#if editingId}
              <button class="btn btn-ghost" on:click={startCreate} disabled={busy}>Отмена</button>
            {/if}
            <button class="btn btn-primary" on:click={saveNotice} disabled={busy || !canAnnouncements}>
              {busy ? 'Сохраняем…' : editingId ? 'Сохранить' : 'Опубликовать'}
            </button>
          </div>

          <div class="kill-switch">
            <div>
              <strong>Kill switch</strong>
              <p>Срочно включает критическое обновление для всех клиентов.</p>
            </div>
            <button
              class="btn btn-danger btn-sm"
              on:click={killSwitch}
              disabled={busy || !caps?.can_kill_switch}
              title={caps?.can_kill_switch ? 'Включить kill switch' : 'Доступно главному админу и владельцу'}
            >
              Включить
            </button>
          </div>
        </section>

        <section class="admin-list">
          <h3>Все объявления ({notices.length})</h3>

          {#if notices.length === 0}
            <p class="settings-hint">Пока нет ни одного объявления.</p>
          {:else}
            {#each notices as item (item.id)}
              <div class="admin-notice" class:inactive={!item.is_active}>
                <div class="admin-notice-head">
                  <span
                    class="tag"
                    class:tag-accent={item.severity === 'soft'}
                    class:tag-incident={item.severity === 'critical'}
                  >
                    {SEVERITIES.find((s) => s.value === item.severity)?.label ?? item.kind}
                  </span>
                  <strong>{item.title}</strong>
                </div>
                <p>{item.body}</p>
                {#if item.target_version}
                  <p class="update-time">
                    Версия {item.target_version}
                    {#if item.min_version} · минимум {item.min_version}{/if}
                    {#if item.platform && item.platform !== 'all'} · {item.platform}{/if}
                  </p>
                {/if}
                <div class="admin-notice-foot">
                  <span class="update-time">
                    {formatDate(item.starts_at)}{#if item.ends_at} — {formatDate(item.ends_at)}{/if}
                  </span>
                  <div class="admin-notice-actions">
                    <button
                      class="mini-btn"
                      on:click={() => toggleNotice(item)}
                      disabled={!canAnnouncements}
                      title={canAnnouncements ? '' : 'Доступно администратору и выше'}
                    >
                      {item.is_active ? 'Выключить' : 'Включить'}
                    </button>
                    <button
                      class="mini-btn"
                      on:click={() => startEdit(item)}
                      disabled={!canAnnouncements}
                      title={canAnnouncements ? '' : 'Доступно администратору и выше'}
                    >
                      Изменить
                    </button>
                    <button
                      class="mini-btn danger"
                      on:click={() => removeNotice(item)}
                      disabled={!canAnnouncements}
                      title={canAnnouncements ? '' : 'Доступно администратору и выше'}
                    >
                      Удалить
                    </button>
                  </div>
                </div>
              </div>
            {/each}
          {/if}
        </section>
      </div>

    {:else if tab === 'reports'}
      <section class="admin-list">
        <div class="reports-head">
          <h3>Жалобы ({activeReports.length} активных)</h3>
          <div class="segmented reports-filter">
            {#each REPORT_FILTERS as filter}
              <button
                class="segment"
                class:active={reportFilter === filter.value}
                on:click={() => (reportFilter = filter.value)}
              >
                {filter.label}
              </button>
            {/each}
          </div>
        </div>

        {#if visibleReports.length === 0}
          <p class="settings-hint">В этой категории жалоб нет.</p>
        {:else}
          {#each visibleReports as report (report.id)}
            <div class="admin-notice report-card">
              <div class="admin-notice-head">
                <span class="tag tag-{report.status === 'open' ? 'incident' : 'info'}">
                  {REPORT_STATUS_LABEL[report.status] ?? report.status}
                </span>
                <strong>
                  {REPORT_REASON_LABEL[report.reason] ?? report.reason}
                </strong>
              </div>

              <p>
                <strong>@{reportTarget(report)}</strong>
                — жалуется <strong>@{reportAuthor(report)}</strong>
              </p>

              {#if report.details}
                <p class="report-details">{report.details}</p>
              {/if}

              {#if report.resolution}
                <p class="report-details"><em>Решение:</em> {report.resolution}</p>
              {/if}

              <div class="report-meta">
                <span class="update-time">{formatDate(report.created_at)}</span>
                {#if report.reviewed_at}
                  <span class="update-time">Проверено: {formatDate(report.reviewed_at)}</span>
                {/if}
              </div>

              {#if !canReviewReports}
                <p class="settings-hint">Только просмотр: разбирать жалобы может модератор и выше.</p>
              {:else if ['open', 'reviewing'].includes(report.status)}
                <div class="field report-note">
                  <label for={`report-note-${report.id}`}>Комментарий проверяющего</label>
                  <input
                    id={`report-note-${report.id}`}
                    bind:value={reportNotes[report.id]}
                    maxlength="2000"
                    placeholder="Что сделано по жалобе"
                    disabled={busy}
                  />
                </div>

                <div class="admin-notice-actions">
                  <button
                    class="mini-btn danger"
                    on:click={() => sanction(report, 'ban')}
                    disabled={busy || !canSanction(report, 'ban')}
                    title={sanctionTitle(report, 'ban')}
                  >
                    Забанить
                  </button>
                  <button
                    class="mini-btn"
                    on:click={() => sanction(report, 'mute')}
                    disabled={busy || !canSanction(report, 'mute')}
                    title={sanctionTitle(report, 'mute')}
                  >
                    Выдать мут
                  </button>
                  <button
                    class="mini-btn"
                    on:click={() => setReportStatus(report, 'dismissed')}
                    disabled={busy}
                  >
                    Отклонить
                  </button>
                  {#if report.status === 'open'}
                    <button
                      class="mini-btn"
                      on:click={() => setReportStatus(report, 'reviewing')}
                      disabled={busy}
                    >
                      Взять в работу
                    </button>
                  {/if}
                  <button
                    class="mini-btn"
                    on:click={() => setReportStatus(report, 'resolved')}
                    disabled={busy}
                  >
                    Решена
                  </button>
                </div>
              {:else}
                <div class="admin-notice-actions">
                  <button
                    class="mini-btn"
                    on:click={() => setReportStatus(report, 'open')}
                    disabled={busy}
                  >
                    Вернуть в работу
                  </button>
                </div>
              {/if}
            </div>
          {/each}
        {/if}
      </section>

    {:else if tab === 'stickers'}
      <section class="admin-list">
        <div class="reports-head">
          <h3>Очередь модерации ({stickerQueue.length})</h3>
          <button class="mini-btn" on:click={loadStickers} disabled={stickerBusy}>Обновить</button>
        </div>

        {#if stickerBusy && stickerQueue.length === 0 && stickerPacks.length === 0}
          <div class="admin-loading"><div class="spinner"></div></div>
        {:else if stickerQueue.length === 0}
          <p class="settings-hint">Новых стикеров на проверке нет.</p>
        {:else}
          {#each stickerQueue as sticker (sticker.id)}
            <div class="admin-notice">
              <div class="sticker-mod">
                <StickerImage {sticker} size={64} />
                <div class="sticker-mod-body">
                  <strong>{sticker.title || 'Без названия'}</strong>
                  <span>
                    Пак «{sticker.pack_name || '—'}»
                    {#if sticker.author_username}· @{sticker.author_username}{/if}
                  </span>
                  <span class="update-time">Загружен {formatDate(sticker.created_at)}</span>
                </div>
              </div>

              <div class="field report-note">
                <label for={`reject-${sticker.id}`}>Причина отклонения (увидит автор)</label>
                <input
                  id={`reject-${sticker.id}`}
                  bind:value={rejectReason[sticker.id]}
                  maxlength="300"
                  placeholder="Например, оскорбительное изображение"
                  disabled={stickerBusy}
                />
              </div>

              <div class="admin-notice-actions">
                <button class="mini-btn" on:click={() => approveSticker(sticker)} disabled={stickerBusy}>
                  Одобрить
                </button>
                <button class="mini-btn" on:click={() => rejectSticker(sticker)} disabled={stickerBusy}>
                  Отклонить
                </button>
                {#if caps?.can_ban}
                  <button
                    class="mini-btn danger"
                    on:click={() => banStickerAuthor(sticker)}
                    disabled={stickerBusy}
                  >
                    Забанить автора
                  </button>
                {/if}
              </div>
            </div>
          {/each}
        {/if}
      </section>

      <section class="admin-list" style="margin-top:16px">
        <h3>Паки ({stickerPacks.length})</h3>
        {#if stickerPacks.length === 0}
          <p class="settings-hint">Паков пока нет.</p>
        {:else}
          <div class="admin-users">
            {#each stickerPacks as pack (pack.id)}
              <div class="admin-user">
                {#if pack.cover_url}
                  <img class="avatar avatar-sm avatar-img" src={pack.cover_url} alt="" />
                {:else}
                  <span class="avatar avatar-sm">{(pack.name || '?').slice(0, 1).toUpperCase()}</span>
                {/if}
                <div class="admin-user-body">
                  <strong>
                    {pack.name}
                    {#if pack.is_official}<span class="badge">официальный</span>{/if}
                    {#if !pack.is_approved}<span class="badge">на проверке</span>{/if}
                    {#if !pack.is_active}<span class="badge">скрыт</span>{/if}
                  </strong>
                  <span>
                    Стикеров: {pack.sticker_count} · на проверке: {pack.pending_count}
                    {#if pack.author_username}· @{pack.author_username}{/if}
                  </span>
                </div>
                <div class="admin-user-actions">
                  <button
                    class="mini-btn"
                    on:click={() => moderatePack(pack, !pack.is_approved)}
                    disabled={stickerBusy}
                  >
                    {pack.is_approved ? 'Отклонить' : 'Одобрить'}
                  </button>
                  <button class="mini-btn" on:click={() => togglePackActive(pack)} disabled={stickerBusy}>
                    {pack.is_active ? 'Скрыть' : 'Показать'}
                  </button>
                  <button class="mini-btn" on:click={() => togglePackOfficial(pack)} disabled={stickerBusy}>
                    {pack.is_official ? 'Снять официальный' : 'Сделать официальным'}
                  </button>
                </div>
              </div>
            {/each}
          </div>
        {/if}
      </section>

    {:else if tab === 'support'}
      {#if !tabAllowed('support')}
        <p class="settings-hint">Поддержка доступна сотрудникам с весом роли от 20.</p>
      {:else}
        <div class="reports-head">
          <div class="segmented reports-filter">
            {#each [
              { value: 'all', label: 'Все' },
              { value: 'open', label: 'Открытые' },
              { value: 'in_progress', label: 'В работе' },
              { value: 'closed', label: 'Закрытые' }
            ] as filter}
              <button
                class="segment"
                class:active={ticketFilter === filter.value}
                on:click={() => { ticketFilter = filter.value; loadTickets(); }}
              >
                {filter.label}
              </button>
            {/each}
          </div>
          <button class="mini-btn" on:click={loadTickets} disabled={ticketBusy}>Обновить</button>
        </div>

        {#if ticketBusy && tickets.length === 0}
          <div class="admin-loading"><div class="spinner"></div></div>
        {:else if tickets.length === 0}
          <p class="settings-hint">Обращений с таким статусом нет.</p>
        {:else}
          <div class="admin-list">
            {#each tickets as ticket (ticket.id)}
              <button class="report-card settings-row-btn" on:click={() => (selectedTicket = ticket)}>
                <div class="report-meta">
                  <strong>#{shortId(ticket.id)}</strong>
                  <span>
                    {ticket.display_name || (ticket.username ? `@${ticket.username}` : 'Пользователь')}
                  </span>
                  <span>{ticket.subject}</span>
                  <span class="tag">{ticket.status}</span>
                  <span>{formatDate(ticket.created_at)}</span>
                </div>
              </button>
            {/each}
          </div>
        {/if}
      {/if}

    {:else if tab === 'roles'}
      {#if !tabAllowed('roles')}
        <p class="settings-hint">Создание и назначение кастомных ролей доступно только владельцу.</p>
      {:else}
        <div class="admin-split">
          <section class="admin-form">
            <h3>Новая роль</h3>
            <div class="field">
              <label for="role-name">Название</label>
              <input id="role-name" bind:value={roleForm.name} maxlength="40" disabled={rolesBusy} />
            </div>
            <div class="admin-row">
              <div class="field">
                <label for="role-weight">Вес (0–99)</label>
                <input id="role-weight" type="number" min="0" max="99" bind:value={roleForm.weight} disabled={rolesBusy} />
              </div>
              <div class="field">
                <label for="role-color">Цвет бейджа</label>
                <input id="role-color" type="color" bind:value={roleForm.color} disabled={rolesBusy} />
              </div>
            </div>
            <div class="settings-section">
              <h3>Права</h3>
              {#each [
                { key: 'can_ban', label: 'Банить' },
                { key: 'can_delete_messages', label: 'Удалять сообщения' },
                { key: 'can_create_stickers', label: 'Создавать стикеры' },
                { key: 'can_audit', label: 'Доступ к аудиту' },
                { key: 'can_support', label: 'Доступ к поддержке' }
              ] as permission}
                <label class="check-row">
                  <input type="checkbox" bind:checked={roleForm.permissions[permission.key]} disabled={rolesBusy} />
                  {permission.label}
                </label>
              {/each}
            </div>
            <button class="btn btn-primary btn-block" on:click={createRole} disabled={rolesBusy}>
              {rolesBusy ? 'Сохраняем…' : 'Создать роль'}
            </button>
          </section>

          <section class="admin-list">
            <h3>Роли и назначение</h3>
            {#if customRoles.length === 0}
              <p class="settings-hint">Кастомных ролей пока нет.</p>
            {:else}
              {#each customRoles as role (role.id)}
                <div class="report-card">
                  <div class="report-meta">
                    <strong style={`color:${role.color || '#22c55e'}`}>{role.name}</strong>
                    <span>Вес {role.weight}</span>
                    <span>#{shortId(role.id)}</span>
                  </div>
                  <div class="report-details">
                    {Object.entries(role.permissions ?? {})
                      .filter(([, value]) => value === true)
                      .map(([key]) => key)
                      .join(', ') || 'без дополнительных прав'}
                  </div>
                  <div class="admin-row" style="margin-top:10px">
                    <button class="mini-btn" on:click={() => (roleForm.assignedRoleId = role.id)}>Выбрать</button>
                    <button class="mini-btn danger" on:click={() => deleteRole(role)} disabled={rolesBusy}>Удалить</button>
                  </div>
                </div>
              {/each}
            {/if}

            <div class="settings-section">
              <h3>Назначить роль пользователю</h3>
              <div class="field">
                <label for="assign-user">Пользователь</label>
                <select id="assign-user" bind:value={roleUserId} disabled={rolesBusy}>
                  <option value="">Выберите пользователя</option>
                  {#each roleUsers as user (user.id)}
                    <option value={user.id}>@{user.username || shortId(user.id)}</option>
                  {/each}
                </select>
              </div>
              <div class="field">
                <label for="assign-role">Кастомная роль</label>
                <select id="assign-role" bind:value={roleForm.assignedRoleId} disabled={rolesBusy}>
                  <option value="">Выберите роль</option>
                  {#each customRoles as role (role.id)}
                    <option value={role.id}>{role.name} · вес {role.weight}</option>
                  {/each}
                </select>
              </div>
              <button class="btn btn-primary btn-block" on:click={assignRole} disabled={rolesBusy || !roleUserId || !roleForm.assignedRoleId}>
                Назначить
              </button>
            </div>
          </section>
        </div>
      {/if}

    {:else if tab === 'settings'}
      {#if !canSettings}
        <p class="settings-hint">Системные настройки доступны владельцу и главному админу.</p>
      {:else if settingsBusy && !settings}
        <div class="admin-loading"><div class="spinner"></div></div>
      {:else if settings}
        <div class="settings-grid">
          <section class="settings-section">
            <h3>Функции</h3>
            <label class="switch-row">
              <span>
                <strong>Звонки</strong>
                <small>Разрешить аудио- и видеозвонки</small>
              </span>
              <input type="checkbox" bind:checked={settings.features.calls} />
            </label>
            <label class="switch-row">
              <span>
                <strong>Загрузка файлов</strong>
                <small>Вложения в сообщениях</small>
              </span>
              <input type="checkbox" bind:checked={settings.features.file_uploads} />
            </label>
            <label class="switch-row">
              <span>
                <strong>Регистрация</strong>
                <small>Открыта для новых пользователей</small>
              </span>
              <input type="checkbox" bind:checked={settings.features.registration} />
            </label>
            <button class="btn btn-primary btn-sm" on:click={() => saveSetting('features')} disabled={settingsBusy}>
              Сохранить
            </button>
          </section>

          <section class="settings-section">
            <h3>Лимиты</h3>
            <div class="field">
              <label for="limit-file">Максимальный размер файла, МБ</label>
              <input id="limit-file" type="number" min="1" bind:value={settings.limits.max_file_mb} />
            </div>
            <div class="field">
              <label for="limit-rate">Сообщений в минуту</label>
              <input id="limit-rate" type="number" min="0" bind:value={settings.limits.messages_per_minute} />
            </div>
            <button class="btn btn-primary btn-sm" on:click={() => saveSetting('limits')} disabled={settingsBusy}>
              Сохранить
            </button>
          </section>

          <section class="settings-section">
            <h3>Тех. работы</h3>
            <label class="switch-row">
              <span>
                <strong>Режим тех. работ</strong>
                <small>Показать баннер всем клиентам</small>
              </span>
              <input type="checkbox" bind:checked={settings.maintenance.enabled} />
            </label>
            <div class="field">
              <label for="maintenance-message">Сообщение</label>
              <textarea id="maintenance-message" rows="2" bind:value={settings.maintenance.message}></textarea>
            </div>
            <button class="btn btn-primary btn-sm" on:click={() => saveSetting('maintenance')} disabled={settingsBusy}>
              Сохранить
            </button>
          </section>

          <section class="settings-section">
            <h3>Стоп-слова</h3>
            <p class="settings-hint">Через запятую или с новой строки. Сообщения с ними отклоняются.</p>
            <textarea rows="5" bind:value={stopWordsText}></textarea>
            <button class="btn btn-primary btn-sm" on:click={() => saveSetting('stop_words')} disabled={settingsBusy}>
              Сохранить
            </button>
          </section>

          <section class="settings-section">
            <h3>Обновления</h3>
            <div class="field">
              <label for="update-min">Минимальная версия</label>
              <input id="update-min" bind:value={settings.updates.min_version} placeholder="0.0.0" />
            </div>
            <div class="field">
              <label for="update-url">Ссылка на загрузку</label>
              <input id="update-url" bind:value={settings.updates.download_url} />
            </div>
            <button class="btn btn-primary btn-sm" on:click={() => saveSetting('updates')} disabled={settingsBusy}>
              Сохранить
            </button>
            <button
              class="btn btn-danger btn-sm"
              on:click={lockOlderThan140}
              disabled={settingsBusy}
              title="Поднять минимальную версию до 1.4.0"
            >
              Заблокировать версии ниже 1.4.0
            </button>
          </section>
        </div>
      {/if}

    {:else if tab === 'audit'}
      <section class="admin-list">
        <div class="reports-head">
          <h3>Журнал действий ({auditFeed.length})</h3>
          <div class="admin-notice-actions">
            <button class="mini-btn" on:click={loadAudit} disabled={auditBusy}>Применить</button>
            <button class="mini-btn" on:click={resetAuditFilters} disabled={auditBusy}>Сбросить</button>
          </div>
        </div>

        <div class="admin-row audit-filters">
          <div class="field">
            <label for="audit-from">С даты</label>
            <input id="audit-from" type="date" bind:value={auditFrom} />
          </div>
          <div class="field">
            <label for="audit-to">По дату</label>
            <input id="audit-to" type="date" bind:value={auditTo} />
          </div>
          <div class="field">
            <label for="audit-action">Действие</label>
            <select id="audit-action" bind:value={auditAction}>
              <option value="">Все действия</option>
              {#each AUDIT_ACTIONS as action}
                <option value={action}>{ACTION_LABEL[action]}</option>
              {/each}
            </select>
          </div>
          <div class="field">
            <label for="audit-admin">Админ</label>
            <select id="audit-admin" bind:value={auditAdmin}>
              <option value="">Все админы</option>
              {#each users.filter((user) => roleOf(user) !== 'user') as user (user.id)}
                <option value={user.id}>@{user.username ?? shortId(user.id)}</option>
              {/each}
            </select>
          </div>
        </div>

        {#if auditBusy}
          <div class="admin-loading"><div class="spinner"></div></div>
        {:else if auditFeed.length === 0}
          <p class="settings-hint">Записей нет.</p>
        {:else}
          <div class="audit-list audit-table">
            <div class="audit-row audit-head">
              <span>Время</span>
              <span>Админ</span>
              <span>Действие</span>
              <span>Цель</span>
              <span>Детали</span>
            </div>
            {#each auditFeed as entry (entry.id)}
              <div class="audit-row">
                <span class="audit-time">{formatDate(entry.created_at)}</span>
                <span class="audit-admin">
                  {entry.admin_username ? `@${entry.admin_username}` : 'система'}
                </span>
                <span class="audit-action">{entry.action_label || ACTION_LABEL[entry.action_type] || entry.action_type}</span>
                <span class="audit-target">
                  {entry.target_username
                    ? `@${entry.target_username}`
                    : entry.target_id ?? (entry.target_user ? shortId(entry.target_user) : '—')}
                </span>
                <span class="audit-meta">{entry.details || auditMeta(entry)}</span>
              </div>
            {/each}
          </div>
        {/if}
      </section>

    {:else}
      <section class="admin-list">
        <div class="reports-head">
          <h3>Пользователи ({filteredUsers.length})</h3>
          <input
            class="search-input admin-user-search"
            bind:value={userSearch}
            placeholder="Поиск по имени, username или ID"
          />
        </div>
        <div class="admin-users">
          {#each filteredUsers as user (user.id)}
            <div class="admin-user">
              <span class="avatar avatar-sm">
                {(user.display_name || user.username || '?').replace(/^@/, '').slice(0, 1).toUpperCase()}
              </span>
              <div class="admin-user-body">
                <strong>
                  {user.display_name || `@${user.username ?? 'без имени'}`}
                  <span class="badge">{ROLE_LABEL[roleOf(user)] ?? roleOf(user)}</span>
                </strong>
                <span>
                  @{user.username ?? '—'} · id {shortId(user.id)} · рег. {formatDate(user.created_at)}
                </span>
                <span class="admin-user-extra">
                  IP {user.last_ip || '—'} · клиент {user.last_client_version || '—'}
                  {#if user.is_banned}<em class="danger-text"> · забанен</em>{/if}
                  {#if isMuted(user)}<em class="warn-text"> · мут до {formatDate(user.muted_until)}</em>{/if}
                </span>
              </div>
              {#if roleOf(user) === 'owner'}
                <span class="tier-select badge-owner">Владелец</span>
              {:else}
                <select
                  class="tier-select"
                  value={roleOf(user)}
                  on:change={(event) => updateRole(user, event.currentTarget.value)}
                  disabled={!canChangeRole(user)}
                  title={roleTitle(user)}
                >
                  {#each ASSIGNABLE_ROLES as role}
                    <option value={role}>{ROLE_LABEL[role]}</option>
                  {/each}
                </select>
              {/if}
              <select
                class="tier-select"
                value={user.tier ?? 'free'}
                on:change={(event) => updateTier(user, event.currentTarget.value)}
                disabled={!canChangeTier(user)}
                title={tierTitle(user)}
              >
                {#each TIERS as tier}
                  <option value={tier}>{TIER_LABEL[tier]}</option>
                {/each}
              </select>
              <div class="admin-user-actions">
                <button
                  class="mini-btn"
                  class:danger={!user.is_banned}
                  on:click={() => setBan(user, !user.is_banned)}
                  disabled={busy || !canModerateUser(user) || (user.is_banned ? false : !caps?.can_ban)}
                  title={user.is_banned ? moderateTitle(user) : canModerateUser(user) && caps?.can_ban ? '' : (moderateTitle(user) || 'Бан доступен администратору и выше')}
                >
                  {user.is_banned ? 'Разбанить' : 'Забанить'}
                </button>
                <button
                  class="mini-btn"
                  on:click={() => warnUser(user)}
                  disabled={busy || !caps?.can_warn || !canModerateUser(user)}
                  title={caps?.can_warn ? moderateTitle(user) : 'Предупреждение доступно модератору и выше'}
                >
                  Предупредить
                </button>
                <select
                  class="tier-select mute-select"
                  value={isMuted(user) ? 'current' : '0'}
                  on:change={(event) => {
                    const value = Number(event.currentTarget.value);
                    if (Number.isFinite(value)) setMute(user, value);
                  }}
                  disabled={busy || !caps?.can_mute || !canModerateUser(user)}
                  title={caps?.can_mute ? moderateTitle(user) || 'Мут' : 'Мут доступен модератору и выше'}
                >
                  <option value="current" disabled>{isMuted(user) ? 'Мут активен' : 'Мут'}</option>
                  <option value="0">Снять мут</option>
                  <option value="60">1 час</option>
                  <option value="1440">24 часа</option>
                  <option value="-1">Навсегда</option>
                </select>
                {#if caps?.can_transfer_owner && user.id !== $profile?.id && roleOf(user) !== 'owner'}
                  <button
                    class="mini-btn"
                    on:click={() => transferOwner(user)}
                    disabled={busy}
                    title="Передать владение этому пользователю"
                  >
                    Передать owner
                  </button>
                {/if}
              </div>
            </div>
          {/each}
        </div>
      </section>
    {/if}
  </div>
</div>
</div>

{#if selectedTicket}
  <TicketDetail
    ticket={selectedTicket}
    on:close={() => (selectedTicket = null)}
    on:updated={onTicketUpdated}
  />
{/if}
