// Ссылки на собранные клиенты. Файлы лежат в public/downloads и копируются
// туда из apps/android и apps/desktop перед деплоем сайта.
export const releases = {
  android: {
    version: '1.0.3',
    file: '/downloads/cipher-talk-1.0.3.apk',
    sizeRu: '22,4 МБ',
    sizeEn: '22.4 MB',
    sha256: '008D41734179E14C8D540A0C73A0A39985B0D0B26BF3CCFFAA189060540E0CE6',
  },
  desktop: {
    version: '1.0.3',
    file: '/downloads/CipherTalk-Setup-1.0.3.exe',
    sizeRu: '2,1 МБ',
    sizeEn: '2.1 MB',
    sha256: '202715A44D79555199CBD0004BB726A2157CA760326E4FEB1D1CA1E326AD97E9',
  },
  portable: {
    version: '1.0.3',
    file: '/downloads/CipherTalk-Desktop.exe',
    sizeRu: '5,1 МБ',
    sizeEn: '5.1 MB',
    sha256: '999A13C9020A8019D92583C29F19A233B9404CF4EDC371C0C977B5DEFDCEE571',
  },
} as const;
