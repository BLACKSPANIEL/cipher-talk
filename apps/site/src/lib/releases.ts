// Ссылки на собранные клиенты. Файлы лежат в public/downloads и копируются
// туда из apps/android и apps/desktop перед деплоем сайта.
export const releases = {
  android: {
    version: '1.0.2',
    file: '/downloads/cipher-talk-1.0.2.apk',
    sizeRu: '13,8 МБ',
    sizeEn: '13.8 MB',
    sha256: '58F93B23ACAA10306A11EA1DDC3FF47FF8FCED5846F5A8F9E46123F194955005',
  },
  desktop: {
    version: '1.0.2',
    file: '/downloads/CipherTalk-Setup-1.0.2.exe',
    sizeRu: '2,0 МБ',
    sizeEn: '2.0 MB',
    sha256: '4707D7FC98A7328DCBA0D09D7148ADDC46F7041031EE83C72228D43C577A0B42',
  },
  portable: {
    version: '1.0.2',
    file: '/downloads/CipherTalk-Desktop.exe',
    sizeRu: '5,1 МБ',
    sizeEn: '5.1 MB',
    sha256: '195AAD41C6CA98F3C911F2BE2159E717CA55EF03B18A74EA9AE89FF3BCD0C122',
  },
} as const;
