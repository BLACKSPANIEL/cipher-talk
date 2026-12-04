import type { LegalDoc } from '../types';

export const acceptableUseEn: LegalDoc = {
  slug: 'acceptable-use',
  title: 'Acceptable Use Policy',
  shortTitle: 'Acceptable Use',
  description:
    'What is prohibited in Cipher Talk, how we respond to violations and how to report a problem.',
  category: 'security',
  updated: 'November 30, 2026',
  version: '2026-11-30',
  related: ['terms', 'security-policy', 'copyright'],
  sections: [
    {
      id: 'purpose',
      title: '1. Purpose',
      blocks: [
        {
          type: 'p',
          text: 'Cipher Talk is built for personal conversations. This policy protects users, the service and third parties from abuse. It supplements the Terms of Service.',
        },
      ],
    },
    {
      id: 'prohibited-content',
      title: '2. Prohibited content',
      blocks: [
        {
          type: 'list',
          items: [
            'Sexual content involving minors.',
            'Content that promotes terrorism, violence or mass murder.',
            'Direct threats, harassment, bullying and hate speech based on origin, religion, sex, orientation, disability or other characteristics.',
            'Fraud, phishing, scam schemes and illegal financial offers.',
            'Malicious code, exploits and instructions for breaking into other systems.',
            'Infringement of copyright, trademarks and other intellectual property rights.',
            'Publishing other people’s personal data without consent (doxxing).',
            'Content explicitly prohibited by applicable law.',
          ],
        },
        {
          type: 'p',
          text: 'Context matters: satire, journalism, education and discussion of problems are not prohibited as such. Direct incitement, threats and actions that create a real risk are prohibited.',
        },
      ],
    },
    {
      id: 'prohibited-behavior',
      title: '3. Prohibited behaviour',
      blocks: [
        {
          type: 'list',
          items: [
            'Attempting to access another person’s account, chat or device.',
            'Circumventing RLS, rate limits, authentication or Realtime policies.',
            'Bulk automated registration, scraping and messaging.',
            'Creating excessive load, denial-of-service attacks or attempts to disrupt the service.',
            'Impersonating another user, project staff or a partner.',
            'Collecting other users’ data without their consent.',
            'Using the service for spam and unwanted messages.',
            'Attempting to evade a block or account deletion.',
          ],
        },
      ],
    },
    {
      id: 'research',
      title: '4. Security research',
      blocks: [
        {
          type: 'p',
          text: 'We welcome responsible vulnerability disclosure. If you act in good faith, stay within your own accounts, do not copy other people’s data and do not disrupt the service, we will not initiate legal claims for your research.',
        },
        {
          type: 'p',
          text: 'The rules and contacts are described in the Security Policy. Public disclosure before a fix can harm users, so please contact us first.',
        },
      ],
    },
    {
      id: 'enforcement',
      title: '5. Enforcement',
      blocks: [
        {
          type: 'p',
          text: 'Depending on severity and repetition, we may:',
        },
        {
          type: 'list',
          items: [
            'Warn you and ask you to stop the violation.',
            'Restrict individual features or request rates.',
            'Temporarily suspend the account.',
            'Delete the account and related data.',
            'Report information to competent authorities where required by law.',
          ],
        },
        {
          type: 'p',
          text: 'We aim to act proportionately and explain the reason where it does not interfere with the safety of other users or an investigation.',
        },
      ],
    },
    {
      id: 'appeals',
      title: '6. Appeals',
      blocks: [
        {
          type: 'p',
          text: 'If you believe a restriction was applied in error, email the support channel (opening before launch). Include your username, a description of the situation and a message ID if available. We will review the decision within a reasonable period.',
        },
        {
          type: 'p',
          text: 'An appeal does not suspend a restriction if it is related to a security threat.',
        },
      ],
    },
    {
      id: 'reporting',
      title: '7. How to report a violation',
      blocks: [
        {
          type: 'p',
          text: 'Report spam, threats, illegal content or copyright infringement to the support channel (opening before launch). Include a link, username, time and a short description. Do not send more personal data than necessary.',
        },
        {
          type: 'p',
          text: 'Copyright complaints follow a separate process described in “Copyright and Complaints”.',
        },
      ],
    },
    {
      id: 'changes',
      title: '8. Changes',
      blocks: [
        {
          type: 'p',
          text: 'We may update this policy when new features or risks appear. The last-updated date is shown at the top of the page.',
        },
      ],
    },
  ],
};
