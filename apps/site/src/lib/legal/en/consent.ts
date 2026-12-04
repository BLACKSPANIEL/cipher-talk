import type { LegalDoc } from '../types';

export const consentEn: LegalDoc = {
  slug: 'consent',
  title: 'Consent to Personal Data Processing',
  shortTitle: 'Data Consent',
  description:
    'Separate consent to personal data processing: data categories, purposes, actions, duration and withdrawal.',
  category: 'data',
  updated: 'November 30, 2026',
  version: '2026-11-30',
  related: ['privacy', 'dpa', 'retention'],
  sections: [
    {
      id: 'scope',
      title: '1. Who gives consent and for what',
      blocks: [
        {
          type: 'p',
          text: 'This consent is given to the Cipher Talk project (“operator”) and covers personal data processing in the Android app, Windows client, website and email requests.',
        },
        {
          type: 'p',
          text: 'Consent is given freely, of your own will and in your own interest. It is not a mandatory condition for entering into a contract where processing is necessary to perform it, but it confirms that you are informed and agree to processing for the purposes described.',
        },
        {
          type: 'callout',
          tone: 'info',
          title: 'Separate from the Privacy Policy',
          text: 'The Privacy Policy explains how we process data. This document records your consent where it is required. Where processing is based on performance of a contract or legitimate interest, consent is not the only basis.',
        },
      ],
    },
    {
      id: 'data',
      title: '2. Data categories',
      blocks: [
        {
          type: 'list',
          items: [
            'The email address provided at registration.',
            'Username and profile status (online, away, offline).',
            'The internal Supabase Auth user ID.',
            'Message text, sender ID, chat ID and send time.',
            'The participant list of a direct chat and join time.',
            'Technical data: IP address, user agent, request time and provider logs.',
            'Support request content, including email and any attached information.',
          ],
        },
        {
          type: 'p',
          text: 'Special categories of personal data (health, political views, religion, biometrics) are not deliberately collected. If you include such information in a message, it is processed as part of that message, but this happens at your initiative.',
        },
        {
          type: 'p',
          text: 'Data of children under 16 is not deliberately collected. If you become aware of such an account, report it to the data-request channel (opening before launch).',
        },
      ],
    },
    {
      id: 'purposes',
      title: '3. Purposes',
      blocks: [
        {
          type: 'list',
          items: [
            'Registration, authentication and session maintenance.',
            'Providing direct chats, message delivery and history storage.',
            'Displaying the chat list, profile and status.',
            'Operating Realtime subscriptions and updating the interface.',
            'Protecting the service from unauthorised access, spam and abuse.',
            'Responding to support requests and restoring access.',
            'Complying with legal requirements where applicable.',
            'Improving stability and fixing errors using aggregated data.',
          ],
        },
        {
          type: 'p',
          text: 'We do not use data for advertising, profiling, sale to third parties or training advertising models. There are no automated decisions that create legal consequences.',
        },
      ],
    },
    {
      id: 'actions',
      title: '4. Processing actions',
      blocks: [
        {
          type: 'p',
          text: 'Consent covers collection, recording, systematisation, accumulation, storage, clarification (updating, modification), extraction, use, transfer (provision, access) to subprocessors, anonymisation, blocking, deletion and destruction.',
        },
        {
          type: 'p',
          text: 'Processing may be automated or non-automated. Transfer occurs only to the extent needed to operate the service and only to the subprocessors listed in “Data Processing and Subprocessors”.',
        },
        {
          type: 'p',
          text: 'Cross-border transfer is possible if Supabase infrastructure is located outside your country. We rely on the provider’s contractual mechanisms and try to select an appropriate region.',
        },
      ],
    },
    {
      id: 'term',
      title: '5. Duration and withdrawal',
      blocks: [
        {
          type: 'p',
          text: 'Consent is valid from registration or from your request until account deletion, withdrawal of consent or termination of processing. For support requests, the period lasts until the request is closed plus a reasonable time afterwards.',
        },
        {
          type: 'p',
          text: 'You may withdraw consent at any time by writing to the data-request channel (opening before launch) from the account email. Withdrawal does not affect the lawfulness of processing performed before receipt. After withdrawal we stop processing unless another lawful basis exists and delete data within the established period.',
        },
        {
          type: 'p',
          text: 'Withdrawal may make it impossible to use the service where processing is necessary for its operation. In that case the account may be deleted.',
        },
      ],
    },
    {
      id: 'rights',
      title: '6. Your rights',
      blocks: [
        {
          type: 'list',
          items: [
            'Receive information about processing and a copy of your data.',
            'Request clarification, blocking or destruction of inaccurate or unlawfully processed data.',
            'Withdraw consent and request that processing stop.',
            'Object to processing based on legitimate interest.',
            'Request deletion of your account and related data.',
            'Challenge the operator’s actions before a competent authority or court.',
          ],
        },
        {
          type: 'p',
          text: 'Requests are accepted at the data-request channel (opening before launch). We may ask you to confirm your identity so that we do not disclose data to someone else. The response period is up to 30 days unless the law provides otherwise.',
        },
      ],
    },
    {
      id: 'withdrawal',
      title: '7. How to withdraw consent',
      blocks: [
        {
          type: 'p',
          text: 'Email the data-request channel (opening before launch) with the subject “Withdrawal of consent”. Include the account email and username. Do not send your password. We will confirm receipt and explain which data will be deleted and which must be retained by law.',
        },
        {
          type: 'p',
          text: 'If you want to keep using the service but limit certain purposes, tell us and we will consider restricting processing.',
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
            { term: 'Operator', text: 'Cipher Talk project' },
            { term: 'Data questions', text: 'The data-request channel (opening before launch)' },
            { term: 'Legal questions', text: 'The legal-questions channel (opening before launch)' },
            { term: 'Data protection contact', text: 'Listed in the Legal Notice' },
          ],
        },
      ],
    },
  ],
};
