import type { LegalDoc } from '../types';

export const eulaEn: LegalDoc = {
  slug: 'eula',
  title: 'End User Licence Agreement',
  shortTitle: 'Licence (EULA)',
  description:
    'Terms for using the Cipher Talk Android app and Windows client: scope of the licence, restrictions, updates and liability.',
  category: 'legal',
  updated: 'November 30, 2026',
  version: '2026-11-30',
  related: ['terms', 'privacy', 'acceptable-use', 'security-policy'],
  sections: [
    {
      id: 'parties',
      title: '1. Parties and subject',
      blocks: [
        {
          type: 'p',
          text: 'This agreement is between you and the Cipher Talk project (“we”, “licensor”) and governs the use of the Cipher Talk client applications for Android and Windows, including updates unless a separate agreement accompanies them.',
        },
        {
          type: 'p',
          text: 'The app is provided as software within the Cipher Talk service. This agreement does not sell you a copy of the app or transfer exclusive rights. It supplements the Terms of Service; if there is a conflict regarding use of the client, this document applies.',
        },
        {
          type: 'p',
          text: 'By installing or using the app you accept this agreement. If you do not agree, uninstall the app and do not use it.',
        },
      ],
    },
    {
      id: 'licence',
      title: '2. Scope of the licence',
      blocks: [
        {
          type: 'p',
          text: 'We grant you a simple (non-exclusive), revocable, non-transferable licence to use the app on devices you own or control, for personal purposes and within the functionality of the MVP.',
        },
        {
          type: 'list',
          items: [
            'Install the app on Android devices and Windows computers you control.',
            'Use the app for personal conversations through your account.',
            'Make backup copies of installation files for personal use where permitted by law.',
          ],
        },
        {
          type: 'p',
          text: 'The licence lasts while you comply with this agreement and the service is available. It ends when you uninstall the app, delete your account or access is terminated under the Terms of Service.',
        },
      ],
    },
    {
      id: 'restrictions',
      title: '3. Restrictions',
      blocks: [
        {
          type: 'p',
          text: 'Unless the law expressly permits otherwise, you may not:',
        },
        {
          type: 'list',
          items: [
            'Decompile, disassemble or otherwise extract the source code, except where expressly permitted by law.',
            'Modify, bypass or disable security checks, RLS restrictions, authentication or rate limits.',
            'Distribute, sell, rent or sublicense the app to third parties.',
            'Use the app for bulk messaging, spam, fraud or other unlawful activity.',
            'Remove copyright or licence notices.',
            'Present the app as your own product or use the Cipher Talk name and logo without permission.',
          ],
        },
        {
          type: 'p',
          text: 'Violating these restrictions may lead to termination of the licence and account suspension. We may report unlawful actions to competent authorities.',
        },
      ],
    },
    {
      id: 'updates',
      title: '4. Updates and support',
      blocks: [
        {
          type: 'p',
          text: 'The app is an MVP distributed as debug builds. Updates are published manually on the website; there is no auto-update. We are not obliged to release updates, fix specific bugs or support older versions.',
        },
        {
          type: 'p',
          text: 'By installing a new version you accept its accompanying terms. If a new version includes a separate agreement, it applies from installation.',
        },
        {
          type: 'p',
          text: 'Support is provided through the support channel (opening before launch) on business days. Response times are estimates, not guarantees.',
        },
      ],
    },
    {
      id: 'third-party',
      title: '5. Third-party components and open source',
      blocks: [
        {
          type: 'p',
          text: 'The app uses third-party libraries and components, including the Supabase SDK, Jetpack Compose, Tauri, Svelte and others. They are distributed under their own licences, which take precedence for the relevant code.',
        },
        {
          type: 'p',
          text: 'If the project repository contains a LICENSE file or licence notices, they form part of the terms for the relevant component. Nothing in this agreement limits rights granted to you by open-source licences.',
        },
      ],
    },
    {
      id: 'security',
      title: '6. Security and encryption',
      blocks: [
        {
          type: 'p',
          text: 'The current MVP does not use end-to-end encryption. Message text is stored in PostgreSQL in plaintext and is technically accessible to the project administrator. Traffic is protected by HTTPS/WSS, and row access is limited by Row Level Security.',
        },
        {
          type: 'callout',
          tone: 'warning',
          title: 'Do not use the MVP for sensitive data',
          text: 'Until E2E is enabled, do not send information through the app that you would not trust a hosting provider with: medical data, documents, passwords or financial information.',
        },
        {
          type: 'p',
          text: 'You are responsible for the security of your device, password and installed applications. We cannot protect a device with malware, root access or physical access by third parties.',
        },
      ],
    },
    {
      id: 'warranty',
      title: '7. Disclaimer of warranties',
      blocks: [
        {
          type: 'p',
          text: 'To the maximum extent permitted by law, the app is provided “as is” and “as available”, without express or implied warranties, including fitness for a particular purpose, freedom from errors, compatibility with a specific device and data preservation.',
        },
        {
          type: 'p',
          text: 'We do not guarantee that the app will run continuously, without errors or with every version of Android and Windows. This does not limit consumer rights that cannot be limited by law.',
        },
      ],
    },
    {
      id: 'liability',
      title: '8. Liability',
      blocks: [
        {
          type: 'p',
          text: 'To the maximum extent permitted by law, we are not liable for indirect, incidental, special or consequential damages, lost profits, loss of data or reputation arising from the use of or inability to use the app.',
        },
        {
          type: 'p',
          text: 'We do not exclude liability for intent, gross negligence, death or personal injury, or for obligations that cannot be limited by law. If you are a consumer, your mandatory rights remain.',
        },
      ],
    },
    {
      id: 'termination',
      title: '9. Termination',
      blocks: [
        {
          type: 'p',
          text: 'You may terminate the licence by uninstalling the app and, if you wish, requesting account deletion. We may terminate the licence if you breach the agreement, create a security risk or if required by law.',
        },
        {
          type: 'p',
          text: 'After termination you must uninstall the app. The sections on restrictions, disclaimer of warranties, liability and governing law survive.',
        },
      ],
    },
    {
      id: 'law',
      title: '10. Governing law and contact',
      blocks: [
        {
          type: 'p',
          text: 'The law specified in the Legal Notice applies to this agreement. Disputes are resolved as described in the Terms of Service and the “Claims and Disputes” document.',
        },
        {
          type: 'p',
          text: 'Licence questions: the legal-questions channel (opening before launch). Support: the support channel (opening before launch). Security: the vulnerability-report channel (opening before launch).',
        },
      ],
    },
  ],
};
