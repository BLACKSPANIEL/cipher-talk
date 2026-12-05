// Ссылки на собранные клиенты. Файлы лежат в public/downloads и копируются
// туда из apps/android и apps/desktop перед деплоем сайта.
export const releases = {
  android: {
    version: '1.0.0-debug',
    file: '/downloads/cipher-talk-1.0.0-debug.apk',
    sizeRu: '13,6 МБ',
    sizeEn: '13.6 MB',
    sha256: 'D0A1D19851F50555D5792D1D978D39F496F50B01CA11DFBFEE8D04A33F484F36',
  },
  desktop: {
    version: '1.0.0',
    file: '/downloads/CipherTalk-Desktop.exe',
    sizeRu: '4,8 МБ',
    sizeEn: '4.8 MB',
    sha256: '631F7760FA88302FE88EAA08D2B524A8692FDD638F175902D369C63BFC6E113E',
  },
} as const;
