// Текущий выпуск продукта. Сборки 1.4.0 Beta публикуются в public/downloads
// после сборки клиентов.
export const currentRelease = {
  version: '1.4.0',
  label: '1.4.0 Beta',
  channel: 'Beta',
  date: {
    ru: '12 декабря 2026 г.',
    en: 'December 12, 2026',
  },
  buildsVersion: '1.4.0',
  buildsNote: {
    ru: 'Клиенты ниже 1.4.0 блокируются экраном обязательного обновления. Установите сборку 1.4.0, чтобы продолжить пользоваться мессенджером.',
    en: 'Clients below 1.4.0 are blocked by the mandatory update screen. Install the 1.4.0 build to keep using the messenger.',
  },
} as const;

// Ссылки на собранные клиенты. Файлы лежат в public/downloads и копируются
// туда из apps/android и apps/desktop перед деплоем сайта.
export const releases = {
  android: {
    version: '1.4.0',
    file: '/downloads/cipher-talk-1.4.0.apk',
    sizeRu: '22,7 МБ',
    sizeEn: '22.7 MB',
    sha256: '476C140F01A9FC65A781B1997F34026F6784581DB8CB811BE0C0F9767FFFEABC',
  },
  desktop: {
    version: '1.4.0',
    file: '/downloads/CipherTalk-Setup-1.4.0.exe',
    sizeRu: '2,1 МБ',
    sizeEn: '2.1 MB',
    sha256: '1DB1D0BFA8467B8F2467731AB362943CFFA8FB08230CE278A85CCDB17193AB38',
  },
  portable: {
    version: '1.4.0',
    file: '/downloads/CipherTalk-Desktop.exe',
    sizeRu: '5,4 МБ',
    sizeEn: '5.4 MB',
    sha256: 'BF9819EC6008EB64DACDC9C2EA2C900BDB9C0F39AF57CD90FAF04213A292B3EB',
  },
} as const;

// Отдельные приложения для сотрудников. Публичных сборок нет: доступ выдаётся
// только ролям staff, поэтому ссылки ведут на внутренние разделы сайта.
export const adminApps = {
  desktop: {
    name: { ru: 'Admin Desktop', en: 'Admin Desktop' },
    platform: { ru: 'Windows', en: 'Windows' },
    file: null,
  },
  mobile: {
    name: { ru: 'Admin Mobile', en: 'Admin Mobile' },
    platform: { ru: 'Android', en: 'Android' },
    file: null,
  },
} as const;
