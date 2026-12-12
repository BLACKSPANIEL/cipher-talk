import type { LegalDoc } from '../types';

export const cookiesEn: LegalDoc = {
  slug: 'cookies',
  title: 'Cookies and Local Storage Policy',
  shortTitle: 'Cookies',
  description:
    'Which cookies and local data the website and apps use, why they are needed and how to control them.',
  category: 'data',
  updated: 'November 30, 2026',
  version: '2026-11-30',
  related: ['privacy', 'dpa', 'retention'],
  sections: [
    {
      id: 'scope',
      title: '1. Scope',
      blocks: [
        {
          type: 'p',
          text: 'This policy explains how cipher-talk-sigma.vercel.app and the Cipher Talk client apps use cookies, localStorage, encrypted preferences and other local storage mechanisms.',
        },
        {
          type: 'p',
          text: 'Cookies are small files a website stores in your browser. App local storage is data kept on your device that is not sent automatically with every request.',
        },
      ],
    },
    {
      id: 'site',
      title: '2. Website: no cookies',
      blocks: [
        {
          type: 'p',
          text: 'The Cipher Talk website is static. We do not set our own cookies and do not use analytics, advertising pixels, A/B tests or third-party tracking scripts.',
        },
        {
          type: 'list',
          items: [
            'No Google Analytics, Plausible, Matomo or similar systems.',
            'No advertising networks or retargeting.',
            'No embedded videos, maps or social widgets that set cookies.',
            'Fonts are served from the system stack, with no requests to Google Fonts.',
            'Downloading the APK or EXE requires no cookie and opens no session.',
          ],
        },
        {
          type: 'p',
          text: 'If you see a cookie on this domain, it was most likely set by your browser, an extension or the hosting provider rather than by the website code. Check the cookie list in your browser settings.',
        },
      ],
    },
    {
      id: 'logs',
      title: '3. Hosting logs',
      blocks: [
        {
          type: 'p',
          text: 'The hosting provider may automatically record the IP address, user agent, request time and requested path. These logs are used for security, diagnostics and attack prevention. We do not use them for profiling.',
        },
        {
          type: 'p',
          text: 'The retention period is set by the provider and is usually several days to several weeks, depending on the plan and settings.',
        },
      ],
    },
    {
      id: 'app',
      title: '4. App: local session',
      blocks: [
        {
          type: 'p',
          text: 'To avoid asking for your password on every launch, the app stores session tokens on the device. These are not cookies and are not sent to the website automatically.',
        },
        {
          type: 'table',
          headers: ['Platform', 'What is stored', 'Where', 'How to remove'],
          rows: [
            [
              'Android',
              'Supabase access and refresh tokens',
              'EncryptedSharedPreferences, key in Android Keystore',
              'Sign out, clear app data or uninstall the app',
            ],
            [
              'Windows',
              'Supabase access and refresh tokens',
              'Application configuration directory',
              'Sign out or delete the configuration directory',
            ],
          ],
        },
        {
          type: 'p',
          text: 'Tokens authenticate requests to Supabase. They do not contain message text. On sign-out the app deletes the local session.',
        },
      ],
    },
    {
      id: 'local-state',
      title: '5. Drafts and interface state',
      blocks: [
        {
          type: 'p',
          text: 'Unsent message text may be kept in app memory while the screen is open. After the app closes or restarts it may be lost. We do not guarantee draft preservation.',
        },
        {
          type: 'p',
          text: 'Theme and language settings, if introduced, may be stored locally. The interface is currently in Russian, and the theme is dark by default.',
        },
      ],
    },
    {
      id: 'control',
      title: '6. How to control cookies',
      blocks: [
        {
          type: 'p',
          text: 'Because the website does not use cookies, blocking cookies in your browser does not affect it. You can delete existing cookies in your browser settings.',
        },
        {
          type: 'list',
          items: [
            'Chrome: Settings → Privacy and security → Third-party cookies.',
            'Firefox: Settings → Privacy & Security.',
            'Safari: Settings → Privacy.',
            'Edge: Settings → Cookies and site permissions.',
          ],
        },
      ],
    },
    {
      id: 'future',
      title: '7. If new technologies are added',
      blocks: [
        {
          type: 'p',
          text: 'If we add analytics, embedded video or other third-party services, we will update this policy, add the necessary banners and, where required, request consent before enabling them.',
        },
      ],
    },
    {
      id: 'contact',
      title: '8. Contact',
      blocks: [
        {
          type: 'p',
          text: 'Questions about cookies and local storage: the data-request channel (opening before launch).',
        },
      ],
    },
  ],
};
