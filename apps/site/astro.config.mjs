import { defineConfig } from 'astro/config';
import tailwind from '@astrojs/tailwind';
import sitemap from '@astrojs/sitemap';

// Старые адреса и страница 404 не должны попадать в карту сайта.
const excludedPaths = new Set(['/admin/', '/privacy/', '/terms/', '/en/privacy/', '/en/terms/', '/404/']);

// Адрес можно переопределить на хостинге: удобно для preview-домена
// Vercel/Cloudflare, пока основной домен ещё не подключён.
const siteUrl = (process.env.PUBLIC_SITE_URL || 'https://cipher-talk-sigma.vercel.app').replace(/\/+$/, '');

export default defineConfig({
  site: siteUrl,
  trailingSlash: 'always',
  integrations: [
    tailwind(),
    sitemap({
      filter: (page) => !excludedPaths.has(new URL(page).pathname),
    }),
  ],
  redirects: {
    // Старые адреса одностраничной версии сайта.
    '/privacy': '/legal/privacy/',
    '/terms': '/legal/terms/',
    '/en/privacy': '/en/legal/privacy/',
    '/en/terms': '/en/legal/terms/',
    // Панель администрирования: люди набирают /admins и получают 404.
    '/admins': '/admin/',
    '/en/admins': '/admin/',
  },
  vite: {
    resolve: {
      alias: {
        '@': '/src',
        '@layouts': '/src/layouts',
        '@components': '/src/components',
        '@lib': '/src/lib',
        '@styles': '/src/styles',
      },
    },
  },
});
