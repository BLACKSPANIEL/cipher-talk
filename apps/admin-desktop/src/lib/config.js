// Public Supabase connection settings.
//
// These are publishable/anon credentials. They are intentionally embedded in the
// client: every request is still protected by Supabase Auth + RLS. Never put a
// service_role key in this application.

const DEFAULT_SUPABASE_URL = 'https://xaxqaubpqotzijdmfeol.supabase.co';
const DEFAULT_SUPABASE_ANON_KEY = 'sb_publishable_sEcc6b6Q0-KWWUfOrWTE5g_V0uI58WE';

function clean(value) {
  return typeof value === 'string' ? value.trim() : '';
}

export const SUPABASE_URL = (
  clean(import.meta.env.VITE_SUPABASE_URL) || DEFAULT_SUPABASE_URL
).replace(/\/+$/, '');

export const SUPABASE_ANON_KEY =
  clean(import.meta.env.VITE_SUPABASE_ANON_KEY) || DEFAULT_SUPABASE_ANON_KEY;

export const APP_VERSION = '1.4.0';
export const SESSION_STORAGE_KEY = 'cipher_admin_session_v1';
