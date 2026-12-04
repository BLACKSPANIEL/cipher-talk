import type { LegalDoc } from '../types';

export const moderationEn: LegalDoc = {
  slug: 'moderation',
  title: 'Moderation, Government Requests and Transparency',
  shortTitle: 'Moderation & Requests',
  description:
    'How we moderate content, respond to reports, handle lawful requests from authorities and report on transparency.',
  category: 'security',
  updated: 'November 30, 2026',
  version: '2026-11-30',
  related: ['acceptable-use', 'terms', 'privacy', 'security-policy'],
  sections: [
    {
      id: 'principles',
      title: '1. Principles',
      blocks: [
        {
          type: 'p',
          text: 'Cipher Talk is a small project without a round-the-clock moderation team. We do not proactively read user messages and do not use automated content filters in the MVP. Moderation starts from a report, a lawful request or obvious abuse discovered during support.',
        },
        {
          type: 'list',
          items: [
            'Legality: we act within applicable law.',
            'Proportionality: the measure must match the severity of the violation.',
            'Transparency: we explain the reason where it does not harm an investigation or safety.',
            'Minimisation: we do not request or disclose more data than necessary.',
            'Appeal: a decision can be reviewed.',
          ],
        },
      ],
    },
    {
      id: 'scope',
      title: '2. What may be moderated',
      blocks: [
        {
          type: 'list',
          items: [
            'Username and profile description if they contain prohibited material or impersonate another person.',
            'Reports of spam, threats, harassment, fraud and illegal content.',
            'Public website materials and support requests.',
            'Behaviour that creates technical load: bulk messaging, automation, bypassing limits.',
            'Message content only to the extent needed to review a specific report or comply with a lawful request.',
          ],
        },
        {
          type: 'callout',
          tone: 'info',
          title: 'We do not scan conversations',
          text: 'The MVP has no automated analysis of message text. This limits proactive moderation but reduces the risk of mass reading of personal data.',
        },
      ],
    },
    {
      id: 'process',
      title: '3. How a report is handled',
      blocks: [
        {
          type: 'list',
          ordered: true,
          items: [
            'The reporter emails the support channel (opening before launch) with a description, links and evidence.',
            'We acknowledge receipt and check whether the information is sufficient.',
            'If needed, we ask the content author for comment and context.',
            'We assess the violation against the Acceptable Use Policy and the law.',
            'We apply a measure: warning, feature restriction, suspension or account deletion.',
            'We inform the reporter and the author of the outcome where appropriate.',
          ],
        },
        {
          type: 'p',
          text: 'Timelines depend on complexity. Simple spam reports are handled faster than copyright disputes or threats.',
        },
      ],
    },
    {
      id: 'measures',
      title: '4. Measures',
      blocks: [
        {
          type: 'table',
          headers: ['Situation', 'Possible measure'],
          rows: [
            ['First minor violation', 'Warning and request to stop'],
            ['Spam or bulk messaging', 'Sending restriction, account suspension'],
            ['Threats, harassment, doxxing', 'Account suspension or deletion'],
            ['Illegal content', 'Data deletion, blocking, reporting to authorities where necessary'],
            ['Bypassing restrictions', 'Blocking the account and related identifiers'],
          ],
        },
        {
          type: 'p',
          text: 'We aim to act proportionately and do not delete an account for a single mistake where there is no security threat. Decisions are recorded internally so they can be reviewed on appeal.',
        },
      ],
    },
    {
      id: 'appeal',
      title: '5. Appeal',
      blocks: [
        {
          type: 'p',
          text: 'If you believe a measure was applied in error, email the support channel (opening before launch) within 30 days of notification. Include your username, a description of the situation and evidence. We will review the decision within a reasonable period and report the result.',
        },
        {
          type: 'p',
          text: 'An appeal does not suspend a restriction if it relates to a security threat, illegal content or an ongoing violation.',
        },
      ],
    },
    {
      id: 'authorities',
      title: '6. Government requests',
      blocks: [
        {
          type: 'p',
          text: 'We consider requests only where there is a lawful basis: a court order, a decision of a competent authority or another document required by law. Each request is checked for jurisdiction, authority and scope.',
        },
        {
          type: 'list',
          items: [
            'We do not create backdoors or provide direct access to infrastructure.',
            'We disclose only the data expressly required and in the minimum amount.',
            'If a request is overly broad or lacks a lawful basis, we may object or refuse.',
            'We notify the user unless prohibited by law or unless it would harm an investigation.',
            'We keep an internal record of requests for transparency reporting.',
          ],
        },
        {
          type: 'callout',
          tone: 'warning',
          title: 'MVP limitation',
          text: 'Because E2E is not enabled yet, we can technically provide message text in response to a lawful request. After E2E is enabled, the server will store ciphertext and the scope of disclosure will change.',
        },
      ],
    },
    {
      id: 'transparency',
      title: '7. Transparency reporting',
      blocks: [
        {
          type: 'p',
          text: 'We plan to publish aggregate statistics: the number of reports, measures applied and lawful requests. At an early stage the numbers may be too small for a meaningful report; in that case we publish an explanation rather than misleading zero tables.',
        },
        {
          type: 'p',
          text: 'We do not disclose information that could identify reporters, victims or staff, and we do not publish data prohibited by law.',
        },
      ],
    },
    {
      id: 'data',
      title: '8. Data and privacy',
      blocks: [
        {
          type: 'p',
          text: 'When reviewing a report we access only the data needed for the review. We do not use it for other purposes and delete it after the case is closed unless we are obliged to retain it longer.',
        },
        {
          type: 'p',
          text: 'Do not include other people’s personal data in a report if it can be avoided. A link, username and time are usually enough to demonstrate a violation.',
        },
      ],
    },
    {
      id: 'contact',
      title: '9. Contact',
      blocks: [
        {
          type: 'definitions',
          items: [
            { term: 'Reports and appeals', text: 'The support channel (opening before launch)' },
            { term: 'Legal requests', text: 'The legal-questions channel (opening before launch)' },
            { term: 'Security', text: 'The vulnerability-report channel (opening before launch)' },
            { term: 'Privacy', text: 'The data-request channel (opening before launch)' },
          ],
        },
      ],
    },
  ],
};
