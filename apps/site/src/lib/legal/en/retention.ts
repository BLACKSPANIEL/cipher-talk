import type { LegalDoc } from '../types';

export const retentionEn: LegalDoc = {
  slug: 'retention',
  title: 'Data Retention and Deletion Policy',
  shortTitle: 'Retention & Deletion',
  description:
    'How long data is kept, how to request account deletion and what happens to backups and logs.',
  category: 'data',
  updated: 'November 30, 2026',
  version: '2026-11-30',
  related: ['privacy', 'dpa', 'cookies'],
  sections: [
    {
      id: 'principles',
      title: '1. Principles',
      blocks: [
        {
          type: 'p',
          text: 'We keep data only for as long as needed to operate the service, maintain security and comply with the law. When data is no longer needed, we delete or anonymise it.',
        },
      ],
    },
    {
      id: 'periods',
      title: '2. Retention by category',
      blocks: [
        {
          type: 'table',
          headers: ['Category', 'Retention period', 'Comment'],
          rows: [
            ['Account and profile', 'While the account exists', 'Deleted on request'],
            ['Messages', 'While the chat or account exists', 'Deleted on request; there is no in-app chat deletion yet'],
            ['Chat metadata', 'Together with the chat', 'Participants and creation time'],
            ['Local session', 'Until sign-out or app removal', 'Tokens on the device'],
            ['Support requests', 'Until closed plus a reasonable period', 'Needed for case history'],
            ['Technical logs', 'Provider-defined limited period', 'Usually days or weeks'],
            ['Backups', 'Not guaranteed', 'Automatic backups are not guaranteed on the Supabase free plan'],
          ],
        },
      ],
    },
    {
      id: 'account-deletion',
      title: '3. Account deletion',
      blocks: [
        {
          type: 'p',
          text: 'The MVP has no “Delete account” button. To delete your account, email the data-request channel (opening before launch) from the address used at sign-up. We may ask for confirmation so that we do not delete someone else’s account.',
        },
        {
          type: 'list',
          items: [
            'After confirmation we delete the profile, chat participation and messages where you are the only participant.',
            'Messages in shared chats may remain for conversation integrity; we will delete them on a separate request where technically possible.',
            'The local session on your device is removed after sign-out or clearing app data.',
          ],
        },
        {
          type: 'p',
          text: 'Completion takes up to 30 days from confirmation unless we have a lawful reason to keep the data longer.',
        },
      ],
    },
    {
      id: 'message-deletion',
      title: '4. Deleting messages and chats',
      blocks: [
        {
          type: 'p',
          text: 'The MVP has no interface for deleting individual messages or chats. You can request deletion by email, specifying your username, the other participant and an approximate time. We will delete the data available to us but cannot guarantee deletion of copies the other participant has already saved.',
        },
      ],
    },
    {
      id: 'legal-hold',
      title: '5. Legal retention',
      blocks: [
        {
          type: 'p',
          text: 'We may retain data longer if required by law, during an investigation, in a dispute or to protect the operator’s rights. In that case access is restricted and data is deleted once the basis disappears.',
        },
      ],
    },
    {
      id: 'backups',
      title: '6. Backups',
      blocks: [
        {
          type: 'p',
          text: 'Automatic backups are not guaranteed on the current Supabase plan. If the provider creates backups, residual data may remain for a limited time after deletion. We cannot guarantee immediate removal from every backup system.',
        },
      ],
    },
    {
      id: 'logs',
      title: '7. Logs',
      blocks: [
        {
          type: 'p',
          text: 'Hosting and Supabase logs are needed for security and diagnostics. We do not use them for profiling. Retention depends on the provider and plan.',
        },
      ],
    },
    {
      id: 'children',
      title: '8. Children’s data',
      blocks: [
        {
          type: 'p',
          text: 'If we learn that an account belongs to a child under 16, we will delete it and related data. You can report this to the data-request channel (opening before launch).',
        },
      ],
    },
    {
      id: 'request',
      title: '9. How to request deletion',
      blocks: [
        {
          type: 'p',
          text: 'Email the data-request channel (opening before launch) with the subject “Account deletion”. Include the account email and username. Do not send your password. We will confirm and ask for clarification if needed.',
        },
      ],
    },
    {
      id: 'changes',
      title: '10. Changes',
      blocks: [
        {
          type: 'p',
          text: 'We may update retention periods when infrastructure or legal requirements change. The last-updated date is shown at the top of the page.',
        },
      ],
    },
  ],
};
