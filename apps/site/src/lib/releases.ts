// Ссылки на собранные клиенты. Файлы лежат в public/downloads и копируются
// туда из apps/android и apps/desktop перед деплоем сайта.
export const releases = {
  android: {
    version: '1.0.1-debug',
    file: '/downloads/cipher-talk-1.0.1-debug.apk',
    sizeRu: '13,7 МБ',
    sizeEn: '13.7 MB',
    sha256: '99E6A7C6BB94C718758913942251A4C76C9418178CE7525A08387289CC89D6EF',
  },
  desktop: {
    version: '1.0.1',
    file: '/downloads/CipherTalk-Setup-1.0.1.exe',
    sizeRu: '2,0 МБ',
    sizeEn: '2.0 MB',
    sha256: 'B87AEC21B3C25F98D3F4C62C72DF12596302C3FA8F8EF0FFD457A9C5ED4B5F2D',
  },
  portable: {
    version: '1.0.1',
    file: '/downloads/CipherTalk-Desktop.exe',
    sizeRu: '4,9 МБ',
    sizeEn: '4.9 MB',
    sha256: 'F07D601704D088CD943B780F1E65673D9B0C96CBBE14E487DE38267FE40884E8',
  },
} as const;
