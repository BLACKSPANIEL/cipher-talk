export const ROLE_WEIGHT = {
  owner: 100,
  super_admin: 80,
  admin: 60,
  moderator: 40,
  helper: 20,
  user: 0
};

export const ROLE_LABEL = {
  owner: 'Владелец',
  super_admin: 'Супер-админ',
  admin: 'Админ',
  moderator: 'Модератор',
  helper: 'Помощник',
  user: 'Пользователь'
};

export const TIER_LABEL = {
  free: 'Free',
  plus: 'Plus',
  elite: 'Elite'
};

export function roleWeight(role) {
  return ROLE_WEIGHT[role] ?? 0;
}

export function roleLabel(role) {
  return ROLE_LABEL[role] ?? role ?? '—';
}

/**
 * Staff may act only on accounts with a strictly lower weight.
 * Owner accounts are never actionable from this panel.
 */
export function canActOn(myRole, targetRole, targetId, myId) {
  if (!targetId || targetId === myId) return false;
  if (targetRole === 'owner') return false;
  return roleWeight(myRole) > roleWeight(targetRole);
}

export function statusLabel(user) {
  if (user?.is_banned) return 'Забанен';
  if (user?.muted_until && new Date(user.muted_until).getTime() > Date.now()) return 'Мут';
  return 'Активен';
}
