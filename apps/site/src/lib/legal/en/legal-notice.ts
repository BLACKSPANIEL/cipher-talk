import type { LegalDoc } from '../types';

export const legalNoticeEn: LegalDoc = {
  slug: 'legal-notice',
  title: 'Legal Notice',
  shortTitle: 'Legal Notice',
  description:
    'Information about the project operator, contacts, responsibility for content and dispute resolution.',
  category: 'legal',
  updated: 'November 30, 2026',
  version: '2026-11-30',
  related: ['terms', 'privacy', 'copyright'],
  sections: [
    {
      id: 'operator',
      title: '1. Project operator',
      blocks: [
        {
          type: 'p',
          text: 'Cipher Talk is an independent messenger development project. The project does not claim affiliation with a large company or state registration unless separately confirmed.',
        },
        {
          type: 'table',
          headers: ['Parameter', 'Value'],
          rows: [
            ['Project name', 'Cipher Talk'],
            ['Operator', 'Cipher Talk project (legal form and name to be stated before commercial launch)'],
            ['Legal contact', 'the legal-questions channel (opening before launch)'],
            ['Privacy contact', 'the data-request channel (opening before launch)'],
            ['Security contact', 'the vulnerability-report channel (opening before launch)'],
            ['Data protection contact (DPO)', 'the data-request channel (opening before launch)'],
            ['EU representative', 'To be stated before publication in the EU where required by law'],
            ['Postal address', 'Available on request for official correspondence'],
            ['Registration details', 'To be provided before commercial publication in the EU, where applicable'],
            ['Document version', '2026-11-30'],
          ],
        },
        {
          type: 'callout',
          tone: 'info',
          title: 'Before publishing in the EU',
          text: 'If the site is published in the EU, add the operator’s full name or company name, postal address, registration number and VAT ID if available. This information must be accessible without a request. Until then, the fields above remain fill-in placeholders and must not be read as confirmation of registration.',
        },
      ],
    },
    {
      id: 'content',
      title: '2. Responsibility for content',
      blocks: [
        {
          type: 'p',
          text: 'We try to keep the information on this website accurate and current but do not guarantee that it is free of errors or outdated details. Technical descriptions refer to the current MVP and may change.',
        },
        {
          type: 'p',
          text: 'Links to third-party sites are provided for convenience. We do not control their content and are not responsible for their terms and practices.',
        },
      ],
    },
    {
      id: 'liability',
      title: '3. Limitation of liability',
      blocks: [
        {
          type: 'p',
          text: 'To the maximum extent permitted by law, the project is not liable for indirect damages, data loss or lost profits related to the use of the website or app. This does not limit consumer rights or liability for intent or gross negligence.',
        },
      ],
    },
    {
      id: 'disputes',
      title: '4. Dispute resolution',
      blocks: [
        {
          type: 'p',
          text: 'The parties will try to resolve a dispute through negotiation. A claim may be sent to the legal-questions channel (opening before launch). If the dispute is not resolved within 30 days, the parties may apply to a competent court.',
        },
        {
          type: 'p',
          text: 'If you are a consumer, you retain the right to go to court and to a consumer protection authority at your place of residence where provided by law.',
        },
      ],
    },
    {
      id: 'ip',
      title: '5. Intellectual property',
      blocks: [
        {
          type: 'p',
          text: 'The name, logo, design and original code are protected by law. Use is permitted only with authorisation or within the limits allowed by law. The complaint process is described in “Copyright and Complaints”.',
        },
      ],
    },
    {
      id: 'online-dispute',
      title: '6. Online dispute resolution',
      blocks: [
        {
          type: 'p',
          text: 'If applicable law requires an online dispute resolution platform link (for example for EU consumers), the relevant link and details must be added before publication. We do not claim participation in a mandatory scheme unless confirmed.',
        },
      ],
    },
    {
      id: 'versions',
      title: '7. Acceptance and document versions',
      blocks: [
        {
          type: 'p',
          text: 'Documents are accepted when an account is created. The user confirms that they have read the Terms of Service, Privacy Policy and Acceptable Use Policy. The acceptance date is the registration date.',
        },
        {
          type: 'p',
          text: 'Each document has a version number and publication date. Current versions and the change history are collected on the “Document versions” page. Previous versions are provided on request at the legal-questions channel (opening before launch).',
        },
        {
          type: 'callout',
          tone: 'warning',
          title: 'MVP limitation',
          text: 'A separate acceptance log recording version, time and IP is not kept yet. We plan to add an explicit checkbox at registration and record the accepted version in the profile. Until then, acceptance is determined by the registration date and version history.',
        },
      ],
    },
    {
      id: 'contact',
      title: '8. Contact',
      blocks: [
        {
          type: 'p',
          text: 'General questions: the general-questions channel (opening before launch). Legal: the legal-questions channel (opening before launch). Support: the support channel (opening before launch). Privacy: the data-request channel (opening before launch).',
        },
      ],
    },
  ],
};
