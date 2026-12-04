import type { LegalDoc } from './types';
import { ruLegalDocs as ruCoreDocs } from './ru';
import { eulaRu } from './ru/eula';
import { consentRu } from './ru/consent';
import { disputesRu } from './ru/disputes';
import { moderationRu } from './ru/moderation';
import { privacyEn } from './en/privacy';
import { termsEn } from './en/terms';
import { cookiesEn } from './en/cookies';
import { dpaEn } from './en/dpa';
import { acceptableUseEn } from './en/acceptable-use';
import { securityPolicyEn } from './en/security-policy';
import { retentionEn } from './en/retention';
import { copyrightEn } from './en/copyright';
import { legalNoticeEn } from './en/legal-notice';
import { eulaEn } from './en/eula';
import { consentEn } from './en/consent';
import { disputesEn } from './en/disputes';
import { moderationEn } from './en/moderation';
import type { Locale } from '../site';

export const ruLegalDocs: LegalDoc[] = [
  ...ruCoreDocs,
  eulaRu,
  consentRu,
  disputesRu,
  moderationRu,
];

export const enLegalDocs: LegalDoc[] = [
  privacyEn,
  termsEn,
  cookiesEn,
  dpaEn,
  acceptableUseEn,
  securityPolicyEn,
  retentionEn,
  copyrightEn,
  legalNoticeEn,
  eulaEn,
  consentEn,
  disputesEn,
  moderationEn,
];

export function getLegalDocs(locale: Locale): LegalDoc[] {
  return locale === 'ru' ? ruLegalDocs : enLegalDocs;
}

export function getLegalDoc(locale: Locale, slug: string): LegalDoc | undefined {
  return getLegalDocs(locale).find((doc) => doc.slug === slug);
}

export const legalCategories = {
  ru: {
    core: 'Основные',
    data: 'Данные',
    security: 'Безопасность',
    legal: 'Правовые',
  },
  en: {
    core: 'Core',
    data: 'Data',
    security: 'Security',
    legal: 'Legal',
  },
} as const;

export type { LegalDoc, LegalSection, LegalBlock } from './types';
