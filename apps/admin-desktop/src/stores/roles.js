import { get, writable } from 'svelte/store';
import { humanError } from '../lib/errors.js';
import { rpc, select } from '../lib/supabase.js';
import { toastError } from './toast.js';

// Единый набор ключей прав. Хранится в roles.permissions (JSONB).
export const PERMISSION_KEYS = [
    { key: 'can_ban', label: 'Банить пользователей' },
    { key: 'can_mute', label: 'Мьютить' },
    { key: 'can_delete_messages', label: 'Удалять сообщения' },
    { key: 'can_moderate_stickers', label: 'Модерировать стикеры' },
    { key: 'can_view_audit', label: 'Просматривать аудит' },
    { key: 'can_manage_tickets', label: 'Управлять тикетами поддержки' }
];

export const roles = writable([]);
export const myPermissions = writable({});
export const loading = writable(false);

export async function loadRoles() {
    loading.set(true);

    // Роли и права загружаются независимо: если user_permissions() недоступен,
    // список ролей всё равно должен появиться в админке.
    try {
        const rows = await select('roles', 'select=*&order=weight.desc,name.asc');
        roles.set(Array.isArray(rows) ? rows : []);
    } catch (error) {
        roles.set([]);
        toastError(humanError(error, 'Не удалось загрузить роли'));
    }

    try {
        const permissions = await rpc('user_permissions');
        myPermissions.set(permissions && !Array.isArray(permissions) ? permissions : {});
    } catch (error) {
        myPermissions.set({});
        toastError(humanError(error, 'Не удалось загрузить права текущей роли'));
    } finally {
        loading.set(false);
    }
}

/**
 * Проверка права у роли пользователя.
 * Источник — roles.permissions, а не жёстко заданная роль вида role === 'admin'.
 */
export function hasPermission(user, key, rolesList = get(roles)) {
    if (!user || !key) return false;
    const role =
        rolesList.find((item) => item.id === user.role_id) ||
        rolesList.find((item) => item.name === user.role);
    return Boolean(role?.permissions?.[key]);
}

/** Проверка права текущего администратора (RPC user_permissions). */
export function can(key) {
    return Boolean(get(myPermissions)?.[key]);
}
