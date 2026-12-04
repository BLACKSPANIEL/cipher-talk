import type { LegalDoc } from '../types';

export const privacyEn: LegalDoc = {
  slug: 'privacy',
  title: 'Privacy Policy',
  shortTitle: 'Privacy',
  description:
    'What data Cipher Talk collects, why we need it, where it is stored and how you can control it.',
  category: 'core',
  updated: 'November 30, 2026',
  version: '2026-11-30',
  related: ['terms', 'cookies', 'dpa', 'retention'],
  sections: [
    {
      id: 'who',
      title: '1. Who is responsible for your data',
      blocks: [
        {
          type: 'p',
          text: 'Cipher Talk is an independent project building a cross-platform messenger for Android and Windows. In this document, “we”, “us” and “controller” mean the Cipher Talk project team, and “you” means a user of the app or a visitor of this website.',
        },
        {
          type: 'p',
          text: 'This policy covers the Android app, the Windows app, this website and any related support requests. It does not cover third-party websites or services you may reach through links.',
        },
        {
          type: 'callout',
          tone: 'warning',
          title: 'Important for the current version',
          text: 'This is an MVP. End-to-end encryption (E2E) is not connected to the clients yet, so message text is stored in the database in plaintext and is technically accessible to the project administrator. Do not send anything through the MVP that you would not trust a hosting provider with.',
        },
        {
          type: 'p',
          text: 'Privacy contact: the data-request channel (opening before launch). Legal questions: the legal-questions channel (opening before launch).',
        },
      ],
    },
    {
      id: 'summary',
      title: '2. At a glance',
      blocks: [
        {
          type: 'table',
          headers: ['Category', 'Examples', 'Purpose', 'Legal basis'],
          rows: [
            ['Account', 'Email, username, user ID, sign-up date', 'Sign-in, profile, linking messages to an account', 'Performance of a contract'],
            ['Messages', 'Text, sender, chat, timestamp', 'Delivery, history, Realtime updates', 'Performance of a contract'],
            ['Metadata', 'Chat participants, creation time, last activity', 'Chat list and message ordering', 'Performance of a contract'],
            ['Technical data', 'IP address, connection time, provider logs', 'Security, diagnostics, abuse prevention', 'Legitimate interest'],
            ['Local session', 'Access and refresh tokens on the device', 'Keeping you signed in between launches', 'Performance of a contract'],
          ],
        },
        {
          type: 'p',
          text: 'We do not sell data, do not use advertising identifiers and do not embed analytics or advertising SDKs. The website has no advertising trackers and no third-party fonts.',
        },
      ],
    },
    {
      id: 'data',
      title: '3. Data we process',
      blocks: [
        { type: 'h3', text: 'Account data' },
        {
          type: 'list',
          items: [
            'The email address you provide at sign-up, and email confirmation status if it is enabled in the Supabase project.',
            'Your username — the public name other people can use to find you in the app.',
            'The internal Supabase Auth user ID.',
            'Profile creation and last-update timestamps.',
            'The profile status you choose (online, away, offline).',
          ],
        },
        { type: 'h3', text: 'Messages and chats' },
        {
          type: 'list',
          items: [
            'The text of messages you send and receive.',
            'Sender ID, chat ID and send time.',
            'The participant list of a direct chat and join time.',
            'Service data needed to show the latest message in the chat list.',
          ],
        },
        { type: 'h3', text: 'Technical data' },
        {
          type: 'list',
          items: [
            'IP address and request time processed by Supabase and the website host.',
            'Connection error details if they reach provider logs.',
            'Any information you voluntarily include in a support request.',
          ],
        },
        { type: 'h3', text: 'Data on your device' },
        {
          type: 'list',
          items: [
            'On Android, session tokens are stored in EncryptedSharedPreferences with a key created in the Android Keystore.',
            'On Windows, session tokens are stored in the application configuration directory; access is governed by your operating-system account permissions.',
            'Local drafts and interface state may exist in app memory and are not uploaded to the server.',
          ],
        },
      ],
    },
    {
      id: 'not-collected',
      title: '4. What we do not collect',
      blocks: [
        {
          type: 'list',
          items: [
            'Contacts, calendar, SMS or call logs.',
            'Precise location or background location.',
            'Advertising identifiers or activity in other apps.',
            'Biometric or health data.',
            'File contents or voice calls — these features do not exist in the MVP.',
            'Bank card data — there are no payments in the MVP.',
            'Cookies or third-party analytics scripts on the website.',
          ],
        },
        {
          type: 'p',
          text: 'If a future feature requires additional data, we will update this policy before enabling it and, where required, ask for consent.',
        },
      ],
    },
    {
      id: 'purposes',
      title: '5. Why we process data',
      blocks: [
        {
          type: 'list',
          items: [
            'Create an account, sign you in and keep the session alive.',
            'Deliver a message to its recipient, store history and show it when you reopen the chat.',
            'Show the chat list, latest messages and participant names.',
            'Operate Realtime subscriptions and update the interface.',
            'Protect the service from unauthorised access, spam and abuse.',
            'Answer support requests and help restore access.',
            'Comply with legal obligations where they apply to us.',
          ],
        },
        {
          type: 'p',
          text: 'We do not use message content to train advertising models, profile users or sell data to third parties. We do not make automated decisions that create legal consequences or significantly affect you.',
        },
      ],
    },
    {
      id: 'legal-basis',
      title: '6. Legal bases',
      blocks: [
        {
          type: 'p',
          text: 'Depending on applicable law, we rely on the following bases:',
        },
        {
          type: 'list',
          items: [
            'Performance of a contract — providing the messenger, storing the account and delivering messages.',
            'Legitimate interest — security, abuse prevention, error diagnostics and protection of the operator’s rights. We aim to ensure this interest does not override your rights and freedoms.',
            'Consent — only where required, for example for optional communications. You may withdraw consent at any time.',
            'Legal obligation — responding to a lawful request from a competent authority or retaining records where the law requires it.',
          ],
        },
        {
          type: 'p',
          text: 'If you are in the European Economic Area, you may lodge a complaint with the supervisory authority in your country of residence, work or the place of the alleged infringement.',
        },
      ],
    },
    {
      id: 'storage',
      title: '7. Where and how data is stored',
      blocks: [
        {
          type: 'p',
          text: 'Data is stored in PostgreSQL on Supabase infrastructure. Supabase Auth handles accounts and tokens, PostgREST handles table access and Realtime delivers new messages. Client connections use HTTPS/WSS.',
        },
        {
          type: 'p',
          text: 'Table access is restricted with Row Level Security (RLS): only chat participants can read a chat. Clients use only the public anon key; the service_role key with full access never ships to devices.',
        },
        {
          type: 'callout',
          tone: 'warning',
          title: 'Message text is not encrypted yet',
          text: 'In the MVP, messages.content stores plaintext. RLS protects messages from other users, but the project administrator and anyone with database access can technically read them. E2E is the next stage of development.',
        },
        {
          type: 'p',
          text: 'On the current Supabase plan, automated backups are not guaranteed and an inactive project may be paused. This affects availability but does not remove our obligation to delete data on request.',
        },
      ],
    },
    {
      id: 'sharing',
      title: '8. Who receives data',
      blocks: [
        {
          type: 'list',
          items: [
            'Supabase Inc. and infrastructure providers that operate the database, authentication and Realtime.',
            'The website host and email provider that process requests and technical logs.',
            'Competent authorities — only under a lawful request and only to the extent required by law.',
            'A successor — in the event of reorganisation or transfer of the project, with continued data protection.',
          ],
        },
        {
          type: 'p',
          text: 'We do not sell personal data or share it with advertising networks. The subprocessor list and roles are described in “Data Processing and Subprocessors”.',
        },
        { type: 'h3', text: 'Government requests' },
        {
          type: 'p',
          text: 'Data may be disclosed to a competent authority only on a lawful basis: a court decision, an order or another document required by law. We check authority, jurisdiction and scope, disclose the minimum necessary data and, where permitted, notify the user. See “Moderation, Government Requests and Transparency” for details.',
        },
      ],
    },
    {
      id: 'transfers',
      title: '9. International transfers',
      blocks: [
        {
          type: 'p',
          text: 'Supabase and its infrastructure providers may process data outside the country where you live, including outside the European Economic Area. In such cases we rely on the provider’s contractual mechanisms and try to select a hosting region that fits the project’s requirements.',
        },
        {
          type: 'p',
          text: 'The actual database region depends on the Supabase project settings. If the physical location of data is critical for you, contact us before registering.',
        },
      ],
    },
    {
      id: 'retention',
      title: '10. Retention',
      blocks: [
        {
          type: 'table',
          headers: ['Category', 'Retention period'],
          rows: [
            ['Account and profile', 'While the account exists; then deleted on request'],
            ['Messages and chats', 'While the chat or account exists; deleted on request'],
            ['Local session', 'Until sign-out, app removal or data clearing'],
            ['Support requests', 'Until the request is closed plus a reasonable period'],
            ['Technical logs', 'A limited period set by the provider; usually several weeks'],
            ['Backups', 'Not guaranteed on the current plan; residual copies may exist for a limited time'],
          ],
        },
        {
          type: 'p',
          text: 'The MVP has no in-app account deletion. To delete your account and related data, email the data-request channel (opening before launch) from the address used at sign-up. We may ask you to confirm ownership so that we do not delete someone else’s account.',
        },
      ],
    },
    {
      id: 'rights',
      title: '11. Your rights',
      blocks: [
        {
          type: 'list',
          items: [
            'Obtain information about the data we process and a copy of it.',
            'Correct inaccurate profile data.',
            'Delete your account and related data unless we have a lawful reason to keep it.',
            'Restrict processing or object to processing based on legitimate interest.',
            'Receive your data in a machine-readable format where applicable.',
            'Withdraw consent where processing is based on consent.',
            'Lodge a complaint with a supervisory authority.',
          ],
        },
        {
          type: 'p',
          text: 'Send requests to the data-request channel (opening before launch). Include the account email and the nature of your request. We respond within 30 days, and if a request is complex we tell you about an extension. We do not charge for a reasonable request but may refuse manifestly unfounded or excessive ones.',
        },
      ],
    },
    {
      id: 'security',
      title: '12. Security',
      blocks: [
        {
          type: 'p',
          text: 'We use HTTPS/WSS, RLS, least-privilege database access, encrypted token storage on Android and dependency updates. Administrative access is restricted and protected by the provider.',
        },
        {
          type: 'p',
          text: 'No service can guarantee absolute security. If an incident affects your data, we will notify you and the competent authorities within the periods required by law and explain what happened and what we are doing.',
        },
        {
          type: 'p',
          text: 'Please report vulnerabilities to the vulnerability-report channel (opening before launch) rather than publishing details before a fix. The process is described in the Security Policy.',
        },
      ],
    },
    {
      id: 'children',
      title: '13. Children',
      blocks: [
        {
          type: 'p',
          text: 'The service is not intended for children under 16. We do not knowingly collect data about children. If you believe a child has created an account, email the data-request channel (opening before launch) and we will delete it.',
        },
      ],
    },
    {
      id: 'changes',
      title: '14. Changes to this policy',
      blocks: [
        {
          type: 'p',
          text: 'We update this policy when the product, infrastructure or legal requirements change. The last-updated date appears at the top of the document. For material changes we will try to notify you in the app or by email before they take effect.',
        },
        {
          type: 'p',
          text: 'If you continue using the service after changes take effect, you accept the updated policy. If you disagree, stop using the service and request account deletion.',
        },
      ],
    },
    {
      id: 'contact',
      title: '15. Contact',
      blocks: [
        {
          type: 'definitions',
          items: [
            { term: 'Privacy', text: 'The data-request channel (opening before launch)' },
            { term: 'Data protection contact (DPO)', text: 'The data-request channel (opening before launch)' },
            { term: 'Legal', text: 'The legal-questions channel (opening before launch)' },
            { term: 'Security', text: 'The vulnerability-report channel (opening before launch)' },
            { term: 'Support', text: 'The support channel (opening before launch)' },
          ],
        },
        {
          type: 'p',
          text: 'We aim to answer within a few business days. Data-subject requests follow the period described in section 11.',
        },
      ],
    },
  ],
};
