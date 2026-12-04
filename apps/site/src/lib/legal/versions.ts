export interface LegalVersionEntry {
  version: string;
  date: { ru: string; en: string };
  summary: { ru: string; en: string };
  changes: { ru: string[]; en: string[] };
}

/**
 * История версий правовых документов.
 *
 * Полные тексты предыдущих версий не публикуются автоматически: их можно
 * запросить через канал для юридических вопросов (откроется до запуска). Здесь фиксируются даты, номера
 * версий и краткое описание изменений — это важно для доказывания акцепта.
 */
export const legalVersionHistory: LegalVersionEntry[] = [
  {
    version: '2026-11-30',
    date: { ru: '30 ноября 2026 г.', en: 'November 30, 2026' },
    summary: {
      ru: 'Добавлены EULA, отдельное согласие на обработку ПДн, претензионный порядок и политика модерации. Расширены реквизиты оператора и порядок акцепта.',
      en: 'Added the EULA, separate data processing consent, claims procedure and moderation policy. Expanded operator details and acceptance rules.',
    },
    changes: {
      ru: [
        'Новый документ: Лицензионное соглашение (EULA).',
        'Новый документ: Согласие на обработку персональных данных.',
        'Новый документ: Претензионный порядок и разрешение споров.',
        'Новый документ: Модерация, запросы госорганов и прозрачность.',
        'Добавлены сведения об операторе, DPO и представителе в ЕС (в виде заполняемых полей).',
        'Добавлен реестр версий документов и порядок фиксации акцепта.',
      ],
      en: [
        'New document: End User Licence Agreement (EULA).',
        'New document: Consent to Personal Data Processing.',
        'New document: Claims and Dispute Resolution.',
        'New document: Moderation, Government Requests and Transparency.',
        'Added operator, DPO and EU representative details (as fill-in fields).',
        'Added a document version register and acceptance recording rules.',
      ],
    },
  },
  {
    version: '2026-11-29',
    date: { ru: '29 ноября 2026 г.', en: 'November 29, 2026' },
    summary: {
      ru: 'Первая полная версия юридического блока: конфиденциальность, условия, cookies, DPA, допустимое использование, безопасность, хранение, авторские права и правовая информация.',
      en: 'First complete legal set: privacy, terms, cookies, DPA, acceptable use, security, retention, copyright and legal notice.',
    },
    changes: {
      ru: [
        'Добавлены 9 документов на русском и английском языках.',
        'Описаны ограничения MVP: отсутствие E2E, групп, файлов, звонков и удаления аккаунта в приложении.',
        'Добавлены контакты для вопросов данных, безопасности и права.',
      ],
      en: [
        'Added 9 documents in Russian and English.',
        'Described MVP limitations: no E2E, groups, files, calls or in-app account deletion.',
        'Added contacts for data, security and legal questions.',
      ],
    },
  },
  {
    version: '2026-11-27',
    date: { ru: '27 ноября 2026 г.', en: 'November 27, 2026' },
    summary: {
      ru: 'Черновая версия документов для закрытого тестирования MVP.',
      en: 'Draft documents for closed MVP testing.',
    },
    changes: {
      ru: [
        'Первичное описание обработки данных и ограничений ответственности.',
        'Внутренняя версия, не предназначенная для публичного запуска.',
      ],
      en: [
        'Initial description of data processing and liability limitations.',
        'Internal version not intended for public launch.',
      ],
    },
  },
];
