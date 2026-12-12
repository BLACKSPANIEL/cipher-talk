# Cipher Talk Admin

Separate desktop admin panel for Cipher Talk 1.4.0.

- Tauri v2 + Svelte 4 + Vite
- Supabase Auth (email/password) with refresh tokens in `localStorage`
- PostgREST data access with the publishable key only
- Dark glassmorphism UI

## Development

```bash
npm install
npm run dev
npm run tauri dev
```

## Build

```bash
npm run build
npm run tauri build
```

The Windows installer target is NSIS.

## Configuration

Copy `.env.example` to `.env` (or set the variables in the shell):

```
VITE_SUPABASE_URL=https://xaxqaubpqotzijdmfeol.supabase.co
VITE_SUPABASE_ANON_KEY=sb_publishable_sEcc6b6Q0-KWWUfOrWTE5g_V0uI58WE
```

Only the public publishable/anon key is used. Never add a `service_role` key to this app.

Access is limited to staff accounts (`admin_capabilities().is_staff === true`).
