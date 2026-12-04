import type { LegalDoc } from '../types';

export const dpaEn: LegalDoc = {
  slug: 'dpa',
  title: 'Data Processing and Subprocessors',
  shortTitle: 'Data Processing',
  description:
    'Roles of the parties, subprocessors, safeguards, international transfers and how data-subject requests are handled.',
  category: 'data',
  updated: 'November 30, 2026',
  version: '2026-11-30',
  related: ['privacy', 'retention', 'security-policy'],
  sections: [
    {
      id: 'roles',
      title: '1. Roles of the parties',
      blocks: [
        {
          type: 'p',
          text: 'For user data, Cipher Talk acts as the controller: it determines the purposes and means of processing. Supabase and infrastructure providers act as processors to the extent needed to operate the service.',
        },
        {
          type: 'p',
          text: 'If you use Cipher Talk on behalf of an organisation and provide us with data about your employees or customers, you may be the controller and we the processor. In that case the parties may enter into a separate data processing agreement (DPA) on request.',
        },
      ],
    },
    {
      id: 'scope',
      title: '2. Subject and scope of processing',
      blocks: [
        {
          type: 'table',
          headers: ['Category', 'Data', 'Purpose'],
          rows: [
            ['Account', 'Email, username, id, status', 'Registration, sign-in, profile'],
            ['Messages', 'Text, sender, chat, time', 'Delivery and history'],
            ['Metadata', 'Participants, creation time, activity', 'Chat list and ordering'],
            ['Technical', 'IP, request time, logs', 'Security and diagnostics'],
          ],
        },
        {
          type: 'p',
          text: 'Special categories of data (health, political views, biometrics) are not requested. A user may include such information in a message on their own initiative; in the MVP it is not encrypted and is stored in the shared database.',
        },
      ],
    },
    {
      id: 'subprocessors',
      title: '3. Subprocessors',
      blocks: [
        {
          type: 'table',
          headers: ['Subprocessor', 'Purpose', 'Data'],
          rows: [
            [
              'Supabase Inc.',
              'PostgreSQL, Auth, Realtime, storage and delivery',
              'Account, messages, metadata, technical data',
            ],
            [
              'Website host (Vercel / Netlify / Cloudflare Pages, depending on deployment)',
              'Static website and downloadable files',
              'IP, user agent, access logs',
            ],
            [
              'Email provider',
              'Receiving and sending support requests',
              'Email, request content',
            ],
          ],
        },
        {
          type: 'p',
          text: 'The list may change as the project develops. We keep the current version on this page and give advance notice of material changes where required by law or contract.',
        },
      ],
    },
    {
      id: 'security',
      title: '4. Safeguards',
      blocks: [
        {
          type: 'list',
          items: [
            'HTTPS/WSS encryption between clients and Supabase.',
            'Row Level Security on chat and message tables.',
            'Least privilege: clients use only the anon key; service_role never leaves the server.',
            'Encrypted session token storage on Android.',
            'Restricted administrative access and unique passwords.',
            'Regular dependency updates and review of changes before builds.',
          ],
        },
        {
          type: 'p',
          text: 'These measures match the current MVP and do not replace formal certification. We do not claim SOC 2, ISO 27001 or a similar audit unless it is separately confirmed.',
        },
      ],
    },
    {
      id: 'transfers',
      title: '5. International transfers',
      blocks: [
        {
          type: 'p',
          text: 'Supabase and its infrastructure providers may process data in different regions. When transferring data outside the EEA we rely on the provider’s contractual mechanisms, including standard contractual clauses where applicable.',
        },
        {
          type: 'p',
          text: 'The database region is selected when the Supabase project is created. If you need a specific region, contact us before you start using the service.',
        },
      ],
    },
    {
      id: 'requests',
      title: '6. Data-subject requests',
      blocks: [
        {
          type: 'p',
          text: 'We help the controller respond to requests for access, rectification, erasure, restriction and portability. Requests from Cipher Talk users can be sent directly to the data-request channel (opening before launch).',
        },
        {
          type: 'p',
          text: 'We may ask for identity confirmation and clarification of the data scope. The response period is 30 days unless the law provides otherwise.',
        },
      ],
    },
    {
      id: 'breach',
      title: '7. Incident notification',
      blocks: [
        {
          type: 'p',
          text: 'If an incident affects personal data, we aim to notify affected users and, where required, the supervisory authority without undue delay. The notification contains what is known at the time: the nature of the incident, data categories, possible consequences and measures taken.',
        },
        {
          type: 'p',
          text: 'We do not hide incidents or claim that none occurred while an investigation is ongoing. If information changes, we provide updates.',
        },
      ],
    },
    {
      id: 'deletion',
      title: '8. Deletion and return of data',
      blocks: [
        {
          type: 'p',
          text: 'After the service is no longer used, data is deleted on request or as described in the Retention Policy. Residual copies in backup systems may exist for a limited time if the provider keeps them.',
        },
        {
          type: 'p',
          text: 'Data exports are provided in a machine-readable format where technically possible and where it does not infringe third-party rights.',
        },
      ],
    },
    {
      id: 'audit',
      title: '9. Reviews and transparency',
      blocks: [
        {
          type: 'p',
          text: 'We can provide a completed security questionnaire, an architecture description and subprocessor information on request. We do not claim formal certification until it has been obtained.',
        },
      ],
    },
    {
      id: 'contact',
      title: '10. Contact',
      blocks: [
        {
          type: 'p',
          text: 'Data processing and DPA questions: the data-request channel (opening before launch). Legal questions: the legal-questions channel (opening before launch).',
        },
      ],
    },
  ],
};
