// Ссылки на собранные клиенты. Файлы лежат в public/downloads и копируются
// туда из apps/android и apps/desktop перед деплоем сайта.
export const releases = {
  android: {
    version: '1.0.1-debug',
    file: '/downloads/cipher-talk-1.0.1-debug.apk',
    sizeRu: '13,7 МБ',
    sizeEn: '13.7 MB',
    sha256: '09899DCD02A41695726B6BDC4FC562162CB7B95CA181604311FA5C690C221D9D',
  },
  desktop: {
    version: '1.0.1',
    file: '/downloads/CipherTalk-Setup-1.0.1.exe',
    sizeRu: '2,0 МБ',
    sizeEn: '2.0 MB',
    sha256: '2DE6C15B84698AB7377B13323BEEAD4B213341257AB0EE7198512B11DE722613',
  },
  portable: {
    version: '1.0.1',
    file: '/downloads/CipherTalk-Desktop.exe',
    sizeRu: '4,9 МБ',
    sizeEn: '4.9 MB',
    sha256: 'A619E6ADC7E7CA31F3AB1E3DAD33C1C979BA89D24336C46861EBBBF54C66CE01',
  },
} as const;
