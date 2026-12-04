import type { LegalDoc } from '../types';

export const termsEn: LegalDoc = {
  slug: 'terms',
  title: 'Terms of Service',
  shortTitle: 'Terms of Service',
  description:
    'Rules for using Cipher Talk: account, content, acceptable behaviour, liability and termination.',
  category: 'core',
  updated: 'November 30, 2026',
  version: '2026-11-30',
  related: ['privacy', 'acceptable-use', 'security-policy', 'legal-notice'],
  sections: [
    {
      id: 'acceptance',
      title: '1. Acceptance of terms',
      blocks: [
        {
          type: 'p',
          text: 'By using Cipher Talk you agree to these Terms, the Privacy Policy, the Acceptable Use Policy and the End User Licence Agreement (EULA) for the client apps. If you do not agree, do not use the service.',
        },
        {
          type: 'p',
          text: 'If you use the service on behalf of an organisation, you confirm that you have authority to accept the terms on its behalf.',
        },
        {
          type: 'p',
          text: 'Acceptance occurs when an account is created. The acceptance date is the registration date, and the current document version is determined by its publication date. The version register is available on the “Document versions” page.',
        },
        { type: 'h3', text: 'Definitions' },
        {
          type: 'definitions',
          items: [
            { term: 'Service', text: 'Cipher Talk — the messenger, website and related infrastructure.' },
            { term: 'User', text: 'A natural person who creates an account or uses the website.' },
            { term: 'Account', text: 'A Supabase Auth record with a profile and settings.' },
            { term: 'Content', text: 'Message text and other materials you send or publish.' },
            { term: 'Client', text: 'The Cipher Talk application for Android or Windows.' },
            { term: 'Operator', text: 'The Cipher Talk project identified in the Legal Notice.' },
            { term: 'Documents', text: 'These Terms, the Privacy Policy, the EULA and other legal documents on the website.' },
          ],
        },
      ],
    },
    {
      id: 'service',
      title: '2. The service',
      blocks: [
        {
          type: 'p',
          text: 'Cipher Talk is a cross-platform messenger for Android and Windows. The current MVP includes email registration, direct chats, message history, Realtime delivery and a profile.',
        },
        {
          type: 'callout',
          tone: 'warning',
          title: 'Not available yet',
          text: 'The MVP has no end-to-end encryption, guest mode, group chats, files, voice or video calls, payments or in-app account deletion. Message text is stored in Postgres and protected by RLS, but not by E2E.',
        },
        {
          type: 'p',
          text: 'The service is provided as is, in a development state. Features may change, break or disappear temporarily. We do not promise uninterrupted operation and offer no SLA unless a separate written agreement says otherwise.',
        },
      ],
    },
    {
      id: 'eligibility',
      title: '3. Eligibility',
      blocks: [
        {
          type: 'p',
          text: 'The service is intended for users aged 16 and over. By creating an account you confirm that you meet this age requirement and have sufficient legal capacity to enter into this agreement.',
        },
        {
          type: 'p',
          text: 'We may restrict access in certain countries where required by law or infrastructure.',
        },
      ],
    },
    {
      id: 'account',
      title: '4. Your account',
      blocks: [
        {
          type: 'list',
          items: [
            'Provide a working email address that you control.',
            'You are responsible for keeping your password and devices secure.',
            'One account is for one person; transferring an account to a third party is prohibited.',
            'Do not create accounts automatically, in bulk or to circumvent restrictions.',
            'Tell us if you notice unauthorised access.',
          ],
        },
        {
          type: 'p',
          text: 'We may ask you to verify ownership of your email or username if abuse is suspected. Refusal to verify may lead to restricted access.',
        },
      ],
    },
    {
      id: 'acceptable-use',
      title: '5. Acceptable use',
      blocks: [
        {
          type: 'p',
          text: 'You agree to follow the Acceptable Use Policy. In short: do not break the law, threaten others, distribute malicious code, spam or attempt to access other people’s accounts or data.',
        },
        {
          type: 'p',
          text: 'The full list of prohibitions, the reporting process and appeal rules are set out in a separate document.',
        },
      ],
    },
    {
      id: 'content',
      title: '6. Your content',
      blocks: [
        {
          type: 'p',
          text: 'You retain rights to the text you send. We do not claim ownership of your messages and do not use them for advertising.',
        },
        {
          type: 'p',
          text: 'To operate the service, you grant us a limited, non-exclusive licence to store, transmit and display your content solely to the extent needed to deliver messages, show history and maintain security. The licence lasts while the content is stored in the service and ends after deletion, except for residual copies and cases where retention is required by law.',
        },
        {
          type: 'p',
          text: 'You are responsible for ensuring that your content does not violate third-party rights or the law. We do not review every message manually but may act on substantiated reports.',
        },
      ],
    },
    {
      id: 'prohibited',
      title: '7. Prohibited actions',
      blocks: [
        {
          type: 'list',
          items: [
            'Violating the law or the rights of others, including copyright and related rights.',
            'Threats, harassment, hate speech or discrimination.',
            'Sexual content involving minors, terrorist content or instructions for violence.',
            'Malicious code, phishing, fraud, spam and bulk messaging.',
            'Unauthorised access to accounts, databases, infrastructure or other people’s messages.',
            'Circumventing RLS, rate limits, authentication or Realtime policies.',
            'Automated registration, scraping or creating excessive load.',
            'Impersonating another person, the project or support staff.',
            'Collecting other users’ data without their consent.',
          ],
        },
        {
          type: 'p',
          text: 'This list is not exhaustive. We may restrict activity that creates a risk for the service, users or third parties.',
        },
      ],
    },
    {
      id: 'ip',
      title: '8. Intellectual property',
      blocks: [
        {
          type: 'p',
          text: 'The Cipher Talk name, logo, website design and original code belong to the project or are used with permission. You may not use them in a way that suggests partnership or endorsement without written consent.',
        },
        {
          type: 'p',
          text: 'Third-party libraries are used under their own licences. If the project repository contains a licence file, it takes precedence for the relevant code.',
        },
        {
          type: 'p',
          text: 'Rights to messages remain with their authors. We do not appropriate them.',
        },
      ],
    },
    {
      id: 'third-party',
      title: '9. Third-party services',
      blocks: [
        {
          type: 'p',
          text: 'The service relies on Supabase (database, authentication, Realtime) and website hosting. Their operation is governed by their own terms and policies. We do not control their infrastructure and are not liable for failures caused by a third party, to the extent permitted by law.',
        },
        {
          type: 'p',
          text: 'Links to third-party sites do not imply endorsement. By visiting them you accept their terms.',
        },
      ],
    },
    {
      id: 'availability',
      title: '10. Availability and changes',
      blocks: [
        {
          type: 'p',
          text: 'We may perform maintenance, update the data schema, change the interface and pause the project. On the Supabase free plan a project may be paused after a period of inactivity, and backups are not guaranteed.',
        },
        {
          type: 'p',
          text: 'We try to give notice of material changes but are not obliged to preserve a specific feature, design or compatibility forever.',
        },
      ],
    },
    {
      id: 'disclaimer',
      title: '11. Disclaimer of warranties',
      blocks: [
        {
          type: 'p',
          text: 'To the maximum extent permitted by law, the service is provided “as is” and “as available”, without express or implied warranties, including fitness for a particular purpose, freedom from errors and data preservation.',
        },
        {
          type: 'p',
          text: 'This does not limit consumer rights that cannot be limited by law.',
        },
      ],
    },
    {
      id: 'liability',
      title: '12. Limitation of liability',
      blocks: [
        {
          type: 'p',
          text: 'To the maximum extent permitted by law, we are not liable for indirect, incidental, special, punitive or consequential damages, lost profits, loss of data or reputation arising from the use of or inability to use the service.',
        },
        {
          type: 'p',
          text: 'We do not exclude or limit liability for intent, gross negligence, death or personal injury, or for obligations that cannot be limited by law.',
        },
      ],
    },
    {
      id: 'termination',
      title: '13. Termination',
      blocks: [
        {
          type: 'p',
          text: 'You may stop using the service at any time and request account deletion. We may suspend or delete an account if you violate the terms, create a risk for others or if required by law.',
        },
        {
          type: 'p',
          text: 'After termination, the sections on intellectual property, disclaimer of warranties, limitation of liability and dispute resolution remain in effect.',
        },
      ],
    },
    {
      id: 'law',
      title: '14. Governing law and disputes',
      blocks: [
        {
          type: 'p',
          text: 'The parties will try to resolve disputes through negotiation. If that fails, the dispute is heard by the court at the operator’s location unless mandatory law requires otherwise.',
        },
        {
          type: 'p',
          text: 'The operator’s specific jurisdiction is stated in the Legal Notice. Until it is filled in, mandatory consumer rules at your place of residence apply.',
        },
      ],
    },
    {
      id: 'changes',
      title: '15. Changes to the terms',
      blocks: [
        {
          type: 'p',
          text: 'We may update these Terms. A new version is published on this page with a date. We will try to give advance notice of material changes. Continued use after changes take effect means acceptance.',
        },
      ],
    },
    {
      id: 'contact',
      title: '16. Contact',
      blocks: [
        {
          type: 'p',
          text: 'Legal: the legal-questions channel (opening before launch). Support: the support channel (opening before launch). Security: the vulnerability-report channel (opening before launch).',
        },
      ],
    },
  ],
};
