export type Locale = 'ru' | 'en';

/**
 * Единая точка с метаданными проекта и контактами.
 *
 * Адрес сайта можно переопределить через PUBLIC_SITE_URL на хостинге.
 * По умолчанию используется основной домен из astro.config.mjs.
 */
const envUrl = (import.meta.env.PUBLIC_SITE_URL ?? '').trim().replace(/\/+$/, '');

export const site = {
  name: 'Cipher Talk',
  url: envUrl || 'https://cipher-talk-sigma.vercel.app',
  tagline: {
    ru: 'Твои разговоры. Только твои.',
    en: 'Your conversations. Yours alone.',
  },
  description: {
    ru: 'Кроссплатформенный мессенджер для Android и Windows: личные чаты, Realtime и один аккаунт на всех устройствах.',
    en: 'A cross-platform messenger for Android and Windows: direct chats, Realtime and one account across devices.',
  },
  // Публичные каналы связи ещё не открыты: вымышленные адреса не публикуем.
  contactsOpen: false,
  contactNote: {
    ru: 'Публичные каналы связи откроются до запуска проекта. Сейчас почтовые ящики не принимаются.',
    en: 'Public contact channels will open before the project launch. Mailboxes are not accepting messages yet.',
  },
  legalUpdated: {
    ru: '30 ноября 2026 г.',
    en: 'November 30, 2026',
  },
  legalVersion: '2026-11-30',
  releaseChannel: {
    ru: 'Beta 1.4.0 · Android + Windows',
    en: 'Beta 1.4.0 · Android + Windows',
  },
} as const;

/** Собирает путь с учётом локали и завершающего слэша. */
export function localePath(locale: Locale, path: string): string {
  const [rawPath, hash] = path.split('#');
  const clean = rawPath.replace(/^\/+|\/+$/g, '');
  const prefix = locale === 'en' ? '/en' : '';
  const base = clean ? `${prefix}/${clean}/` : `${prefix}/`;
  return hash ? `${base}#${hash}` : base;
}

/** Путь к той же странице в другой локали. */
export function switchLocalePath(locale: Locale, path: string): string {
  return localePath(locale === 'ru' ? 'en' : 'ru', path);
}

/** Убирает языковой префикс из pathname. */
export function logicalPath(pathname: string): string {
  const withoutEn = pathname.replace(/^\/en(?=\/|$)/, '');
  const clean = withoutEn.replace(/\/+$/g, '');
  return clean || '/';
}
