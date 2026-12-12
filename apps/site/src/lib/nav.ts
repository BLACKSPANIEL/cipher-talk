import { localePath, type Locale } from './site';

export interface NavItem {
  label: string;
  href: string;
}

export interface FooterGroup {
  title: string;
  items: NavItem[];
}

export function navItems(locale: Locale): NavItem[] {
  const t =
    locale === 'ru'
      ? {
          features: 'Возможности',
          security: 'Безопасность',
          download: 'Загрузка',
          news: 'Новости',
          faq: 'FAQ',
          legal: 'Документы',
        }
      : {
          features: 'Features',
          security: 'Security',
          download: 'Download',
          news: 'News',
          faq: 'FAQ',
          legal: 'Legal',
        };

  return [
    { label: t.features, href: localePath(locale, '/features') },
    { label: t.security, href: localePath(locale, '/security') },
    { label: t.download, href: localePath(locale, '/download') },
    { label: t.news, href: localePath(locale, '/news') },
    { label: t.faq, href: localePath(locale, '/faq') },
    { label: t.legal, href: localePath(locale, '/legal') },
  ];
}

export function footerGroups(locale: Locale): FooterGroup[] {
  if (locale === 'ru') {
    return [
      {
        title: 'Продукт',
        items: [
          { label: 'Возможности', href: localePath(locale, '/features') },
          { label: 'Безопасность', href: localePath(locale, '/security') },
          { label: 'Скачать', href: localePath(locale, '/download') },
          { label: 'Новости', href: localePath(locale, '/news') },
          { label: 'Что нового', href: localePath(locale, '/changelog') },
          { label: 'Планы', href: localePath(locale, '/roadmap') },
          { label: 'Модель угроз', href: localePath(locale, '/threat-model') },
        ],
      },
      {
        title: 'Правовые документы',
        items: [
          { label: 'Условия использования', href: localePath(locale, '/legal/terms') },
          { label: 'Конфиденциальность', href: localePath(locale, '/legal/privacy') },
          { label: 'Лицензия (EULA)', href: localePath(locale, '/legal/eula') },
          { label: 'Допустимое использование', href: localePath(locale, '/legal/acceptable-use') },
          { label: 'Авторские права', href: localePath(locale, '/legal/copyright') },
          { label: 'Правовая информация', href: localePath(locale, '/legal/legal-notice') },
          { label: 'Все документы', href: localePath(locale, '/legal') },
        ],
      },
      {
        title: 'Данные и безопасность',
        items: [
          { label: 'Cookies', href: localePath(locale, '/legal/cookies') },
          { label: 'Обработка данных', href: localePath(locale, '/legal/dpa') },
          { label: 'Согласие на обработку', href: localePath(locale, '/legal/consent') },
          { label: 'Политика безопасности', href: localePath(locale, '/legal/security-policy') },
          { label: 'Хранение и удаление', href: localePath(locale, '/legal/retention') },
          { label: 'Модерация и запросы', href: localePath(locale, '/legal/moderation') },
          { label: 'Претензии и споры', href: localePath(locale, '/legal/disputes') },
          { label: 'Версии документов', href: localePath(locale, '/legal/versions') },
        ],
      },
      {
        title: 'Проект',
        items: [
          { label: 'О проекте', href: localePath(locale, '/about') },
          { label: 'FAQ', href: localePath(locale, '/faq') },
          { label: 'Контакты', href: localePath(locale, '/contacts') },
          { label: 'Админ-приложения', href: localePath(locale, '/download#admin') },
        ],
      },
    ];
  }

  return [
    {
      title: 'Product',
      items: [
        { label: 'Features', href: localePath(locale, '/features') },
        { label: 'Security', href: localePath(locale, '/security') },
        { label: 'Download', href: localePath(locale, '/download') },
        { label: 'News', href: localePath(locale, '/news') },
        { label: 'Changelog', href: localePath(locale, '/changelog') },
        { label: 'Roadmap', href: localePath(locale, '/roadmap') },
        { label: 'Threat model', href: localePath(locale, '/threat-model') },
      ],
    },
    {
      title: 'Legal documents',
      items: [
        { label: 'Terms of Service', href: localePath(locale, '/legal/terms') },
        { label: 'Privacy Policy', href: localePath(locale, '/legal/privacy') },
        { label: 'Licence (EULA)', href: localePath(locale, '/legal/eula') },
        { label: 'Acceptable Use', href: localePath(locale, '/legal/acceptable-use') },
        { label: 'Copyright', href: localePath(locale, '/legal/copyright') },
        { label: 'Legal Notice', href: localePath(locale, '/legal/legal-notice') },
        { label: 'All documents', href: localePath(locale, '/legal') },
      ],
    },
    {
      title: 'Data and security',
      items: [
        { label: 'Cookies', href: localePath(locale, '/legal/cookies') },
        { label: 'Data Processing', href: localePath(locale, '/legal/dpa') },
        { label: 'Data Consent', href: localePath(locale, '/legal/consent') },
        { label: 'Security Policy', href: localePath(locale, '/legal/security-policy') },
        { label: 'Retention & Deletion', href: localePath(locale, '/legal/retention') },
        { label: 'Moderation & Requests', href: localePath(locale, '/legal/moderation') },
        { label: 'Claims & Disputes', href: localePath(locale, '/legal/disputes') },
        { label: 'Document versions', href: localePath(locale, '/legal/versions') },
      ],
    },
    {
      title: 'Project',
      items: [
        { label: 'About', href: localePath(locale, '/about') },
        { label: 'FAQ', href: localePath(locale, '/faq') },
        { label: 'Contacts', href: localePath(locale, '/contacts') },
        { label: 'Admin Apps', href: localePath(locale, '/download#admin') },
      ],
    },
  ];
}
