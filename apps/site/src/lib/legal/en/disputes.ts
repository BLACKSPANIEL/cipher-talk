import type { LegalDoc } from '../types';

export const disputesEn: LegalDoc = {
  slug: 'disputes',
  title: 'Claims and Dispute Resolution',
  shortTitle: 'Claims & Disputes',
  description:
    'How to submit a claim, what information to include, our response times and how a dispute proceeds afterwards.',
  category: 'legal',
  updated: 'November 30, 2026',
  version: '2026-11-30',
  related: ['terms', 'legal-notice', 'copyright'],
  sections: [
    {
      id: 'general',
      title: '1. General',
      blocks: [
        {
          type: 'p',
          text: 'This document sets out the pre-litigation procedure for disputes between a user and the Cipher Talk project. It applies to use of the service, payments (if introduced), data processing and intellectual property.',
        },
        {
          type: 'p',
          text: 'The parties aim to resolve disputes voluntarily and within a reasonable period. Going to court before sending a claim does not deprive you of protection where the law does not require a mandatory pre-litigation step.',
        },
        {
          type: 'p',
          text: 'If you are a consumer, this document does not limit your statutory consumer rights and does not change jurisdiction that is mandatory for consumers.',
        },
      ],
    },
    {
      id: 'how',
      title: '2. How to submit a claim',
      blocks: [
        {
          type: 'p',
          text: 'Send a claim to the legal-questions channel (opening before launch) with the subject “Claim”. Include the information listed below. If you act for an organisation or rights holder, attach confirmation of authority.',
        },
        {
          type: 'list',
          items: [
            'Your name or company name and contact email.',
            'Username and, if available, account email.',
            'A description of the situation: what happened, when and under which circumstances.',
            'Links, screenshots, message IDs or other evidence.',
            'Your demand: what you ask us to do.',
            'The amount claimed, if money is involved, and its calculation.',
            'Date and signature (for an email claim, your name and date are sufficient).',
          ],
        },
        {
          type: 'p',
          text: 'Do not send your password, full bank card details or other people’s personal data. If we need more information, we will request it separately.',
        },
      ],
    },
    {
      id: 'timeline',
      title: '3. Response times',
      blocks: [
        {
          type: 'table',
          headers: ['Stage', 'Period'],
          rows: [
            ['Acknowledgement of receipt', 'Up to 3 business days'],
            ['Initial review and request for clarification', 'Up to 10 business days'],
            ['Substantive response', 'Up to 30 calendar days from receipt of complete information'],
            ['Complex cases', 'Up to 45 calendar days with notice of extension'],
          ],
        },
        {
          type: 'p',
          text: 'Periods may be extended if database review, provider communication or document collection is required. We notify you of an extension at the email provided in the claim.',
        },
      ],
    },
    {
      id: 'response',
      title: '4. Response to a claim',
      blocks: [
        {
          type: 'p',
          text: 'The response is sent to the email from which the claim was received or to the address stated in the text. It contains the decision, reasoning and, if the demand is rejected, the grounds.',
        },
        {
          type: 'p',
          text: 'If we accept the demand, we state the method and deadline for fulfilment. If the demand involves data deletion, we may request identity confirmation and clarification of scope.',
        },
        {
          type: 'p',
          text: 'A response is not an admission of guilt and does not prevent either party from going to court or a mediator.',
        },
      ],
    },
    {
      id: 'court',
      title: '5. Court resolution',
      blocks: [
        {
          type: 'p',
          text: 'If a dispute is not resolved pre-litigation, either party may apply to a competent court under the jurisdiction rules established by law. Consumers retain the right to apply at their place of residence where provided by law.',
        },
        {
          type: 'p',
          text: 'The governing law is stated in the Legal Notice. Until the operator details are filled in, mandatory rules protecting the user apply.',
        },
      ],
    },
    {
      id: 'consumer',
      title: '6. Consumer rights',
      blocks: [
        {
          type: 'p',
          text: 'If the service ever becomes paid, consumer protection rules will apply: the right to information, service quality, refunds in cases provided by law and recourse to competent authorities.',
        },
        {
          type: 'p',
          text: 'The service is currently free and there are no payments. This does not remove responsibility for quality and secure data processing.',
        },
      ],
    },
    {
      id: 'class',
      title: '7. Collective and mass claims',
      blocks: [
        {
          type: 'p',
          text: 'If several users send identical claims, we may review them together but will respond to each claimant separately unless they state otherwise.',
        },
      ],
    },
    {
      id: 'contact',
      title: '8. Contact',
      blocks: [
        {
          type: 'definitions',
          items: [
            { term: 'Claims', text: 'The legal-questions channel (opening before launch)' },
            { term: 'Support', text: 'The support channel (opening before launch)' },
            { term: 'Privacy', text: 'The data-request channel (opening before launch)' },
          ],
        },
        {
          type: 'p',
          text: 'A postal address for official correspondence is available on request. We do not publish the developers’ home address.',
        },
      ],
    },
  ],
};
