import type { LegalDoc } from '../types';

export const securityPolicyEn: LegalDoc = {
  slug: 'security-policy',
  title: 'Security and Vulnerability Disclosure Policy',
  shortTitle: 'Security',
  description:
    'How we protect the service, which limitations the MVP has and how to report a vulnerability responsibly.',
  category: 'security',
  updated: 'November 30, 2026',
  version: '2026-11-30',
  related: ['privacy', 'dpa', 'acceptable-use'],
  sections: [
    {
      id: 'status',
      title: '1. Status and supported versions',
      blocks: [
        {
          type: 'p',
          text: 'Cipher Talk is an MVP. Only the latest published debug builds for Android and Windows are supported. Older builds may contain known bugs and do not receive fixes.',
        },
        {
          type: 'callout',
          tone: 'warning',
          title: 'Known limitation',
          text: 'The MVP does not use end-to-end encryption. Message text is stored in Postgres and protected by RLS, but the project administrator can technically read it. This is a known limitation of the current version, not a vulnerability.',
        },
      ],
    },
    {
      id: 'reporting',
      title: '2. How to report a vulnerability',
      blocks: [
        {
          type: 'p',
          text: 'Email the vulnerability-report channel (opening before launch). Please include:',
        },
        {
          type: 'list',
          items: [
            'A short description of the issue and its potential impact.',
            'The affected platform (Android, Windows, website, Supabase configuration).',
            'Reproduction steps or a proof of concept.',
            'The app version, build and, if applicable, a device identifier.',
            'Your contact details and preferred communication channel.',
          ],
        },
        {
          type: 'p',
          text: 'Do not attach other people’s personal data and do not go beyond your own account. If a demonstration requires another user’s data, stop and describe the scenario in text.',
        },
      ],
    },
    {
      id: 'scope',
      title: '3. Scope',
      blocks: [
        {
          type: 'table',
          headers: ['In scope', 'Out of scope'],
          rows: [
            ['Android client and its local storage', 'Social engineering and phishing'],
            ['Windows client and its configuration', 'Attacks on the device or physical access'],
            ['Website and static files', 'Supabase vulnerabilities outside our configuration layer'],
            ['RLS policies and data schema', 'DoS attacks and load testing without prior agreement'],
            ['Realtime subscriptions and access rights', 'Third-party libraries without a reproducible scenario'],
          ],
        },
      ],
    },
    {
      id: 'safe-harbor',
      title: '4. Safe harbour',
      blocks: [
        {
          type: 'p',
          text: 'If you act in good faith, comply with the law, do not copy or publish other people’s data, do not disrupt the service and give us reasonable time to fix the issue, we will not initiate legal claims for your research.',
        },
        {
          type: 'p',
          text: 'This does not authorise access to other accounts, data modification, payment circumvention (if payments are introduced) or attacks on provider infrastructure.',
        },
      ],
    },
    {
      id: 'process',
      title: '5. How we handle reports',
      blocks: [
        {
          type: 'list',
          items: [
            'Acknowledge receipt within a few business days.',
            'Perform an initial assessment and request details if needed.',
            'Fix the issue and prepare an update.',
            'Agree on a public disclosure date with you.',
            'Credit the reporter if they agree.',
          ],
        },
        {
          type: 'p',
          text: 'Timelines depend on complexity. We do not promise a fixed payment: there is no bug bounty programme at the moment.',
        },
      ],
    },
    {
      id: 'measures',
      title: '6. Safeguards',
      blocks: [
        {
          type: 'list',
          items: [
            'HTTPS/WSS for all network connections.',
            'RLS on conversations, conversation_participants and messages.',
            'Validation of sender_id and chat membership on message insert.',
            'No anon access to chat tables.',
            'service_role stored only on the server.',
            'EncryptedSharedPreferences for tokens on Android.',
            'Dependency updates and build review before release.',
          ],
        },
      ],
    },
    {
      id: 'limitations',
      title: '7. Known limitations',
      blocks: [
        {
          type: 'list',
          items: [
            'No E2E: the server can see message text.',
            'No formal audit or certification.',
            'No guaranteed backups on the current plan.',
            'Debug builds may contain debug symbols and are not optimised.',
            'No in-app account deletion — only on request.',
            'No limit on the number of devices per account.',
          ],
        },
        {
          type: 'p',
          text: 'We update this list as the project evolves. If a limitation is critical for your use case, contact us before using the service.',
        },
      ],
    },
    {
      id: 'contact',
      title: '8. Contact',
      blocks: [
        {
          type: 'p',
          text: 'Vulnerabilities and incidents: the vulnerability-report channel (opening before launch). General questions: the support channel (opening before launch).',
        },
      ],
    },
  ],
};
