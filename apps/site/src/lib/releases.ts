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
    sha256: 'CFB0A47A88F501676E2E2C087D83A10857EB64B5AA7E1E73FF12776E70ECE27F',
  },
} as const;
