import type { LegalDoc } from '../types';

export const copyrightEn: LegalDoc = {
  slug: 'copyright',
  title: 'Copyright and Complaints',
  shortTitle: 'Copyright',
  description:
    'Who owns messages and website materials, how to file a copyright complaint and what happens next.',
  category: 'legal',
  updated: 'November 30, 2026',
  version: '2026-11-30',
  related: ['terms', 'acceptable-use', 'legal-notice'],
  sections: [
    {
      id: 'ownership',
      title: '1. Content ownership',
      blocks: [
        {
          type: 'p',
          text: 'Rights to messages belong to their authors. We do not claim your text and do not use it for advertising. The Cipher Talk name, logo, website design and original code belong to the project or are used with permission.',
        },
        {
          type: 'p',
          text: 'Third-party libraries are distributed under their own licences. If the repository contains a LICENSE file, it defines the terms for the relevant code.',
        },
      ],
    },
    {
      id: 'license',
      title: '2. Licence to host content',
      blocks: [
        {
          type: 'p',
          text: 'By sending a message you allow us to store, transmit and display it to the extent needed to operate the service. This licence is non-exclusive, does not transfer ownership and ends after the content is deleted, except for residual copies and cases where retention is required by law.',
        },
      ],
    },
    {
      id: 'complaint',
      title: '3. How to file a complaint',
      blocks: [
        {
          type: 'p',
          text: 'If you believe your copyrighted work is used in Cipher Talk without permission, email the legal-questions channel (opening before launch). To let us act, include:',
        },
        {
          type: 'list',
          items: [
            'Your name, contact email and, if you act for the rights holder, confirmation of authority.',
            'A description of the protected work and evidence of rights (registration, publication, contract).',
            'A link or exact location of the infringement: username, chat, time, screenshot.',
            'A statement of good-faith belief that the use is not authorised.',
            'A statement that the information is accurate and consent to processing it for the complaint.',
            'An electronic signature or equivalent.',
          ],
        },
        {
          type: 'p',
          text: 'Do not send more personal data than necessary. We may reject or ask to clarify complaints without sufficient information.',
        },
      ],
    },
    {
      id: 'process',
      title: '4. What happens after a complaint',
      blocks: [
        {
          type: 'list',
          items: [
            'We acknowledge receipt and check that the information is complete.',
            'If needed, we ask the content author for comment.',
            'We may temporarily hide or remove the disputed content.',
            'We inform the complainant of the outcome within a reasonable period.',
            'We keep a record of repeat violations.',
          ],
        },
        {
          type: 'p',
          text: 'We are not a court and do not resolve ownership disputes. If the parties disagree, they may go to court or a mediator.',
        },
      ],
    },
    {
      id: 'counter',
      title: '5. Author’s counter-notice',
      blocks: [
        {
          type: 'p',
          text: 'If your content was removed following a complaint, you may send a counter-notice to the legal-questions channel (opening before launch). Explain why the use is lawful (permission, quotation, public domain, misidentification) and attach evidence. We may restore the content if the complaint is not substantiated.',
        },
      ],
    },
    {
      id: 'repeat',
      title: '6. Repeat infringement',
      blocks: [
        {
          type: 'p',
          text: 'We may restrict or delete the account of a user who repeatedly infringes copyright. The decision takes into account severity, repetition and evidence.',
        },
      ],
    },
    {
      id: 'trademark',
      title: '7. Trademarks and name',
      blocks: [
        {
          type: 'p',
          text: 'Do not use the Cipher Talk name and logo in a way that suggests partnership, endorsement or official representation without written permission. Good-faith mentions in reviews and news are allowed.',
        },
      ],
    },
    {
      id: 'contact',
      title: '8. Contact',
      blocks: [
        {
          type: 'p',
          text: 'Complaints and questions: the legal-questions channel (opening before launch). Support: the support channel (opening before launch).',
        },
      ],
    },
  ],
};
