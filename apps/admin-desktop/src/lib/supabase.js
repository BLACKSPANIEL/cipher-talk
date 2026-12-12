import { SESSION_STORAGE_KEY, SUPABASE_ANON_KEY, SUPABASE_URL } from './config.js';

let currentSession = null;
let refreshPromise = null;
let expiredHandler = null;

function storageGet(key) {
  try {
    return window.localStorage.getItem(key);
  } catch {
    return null;
  }
}

function storageSet(key, value) {
  try {
    if (value === null) window.localStorage.removeItem(key);
    else window.localStorage.setItem(key, value);
  } catch {
    // localStorage can be unavailable in hardened environments; the in-memory
    // session still works for the current run.
  }
}

function persistSession(session) {
  currentSession = session;
  storageSet(SESSION_STORAGE_KEY, session ? JSON.stringify(session) : null);
}

function readStoredSession() {
  const raw = storageGet(SESSION_STORAGE_KEY);
  if (!raw) return null;
  try {
    const parsed = JSON.parse(raw);
    if (!parsed?.access_token) return null;
    return parsed;
  } catch {
    storageSet(SESSION_STORAGE_KEY, null);
    return null;
  }
}

async function parseResponse(response) {
  const text = await response.text();
  let data = null;

  if (text) {
    try {
      data = JSON.parse(text);
    } catch {
      data = text;
    }
  }

  if (!response.ok) {
    const message =
      data?.msg ||
      data?.message ||
      data?.error_description ||
      data?.error ||
      (typeof data === 'string' ? data : '') ||
      `HTTP ${response.status}`;
    const error = new Error(String(message));
    error.status = response.status;
    error.code = data?.code;
    error.details = data?.details;
    error.hint = data?.hint;
    throw error;
  }

  return data;
}

function normalizeAuthPayload(data) {
  if (!data?.access_token) {
    throw new Error('Сервер не вернул access token.');
  }

  return {
    access_token: data.access_token,
    refresh_token: data.refresh_token || null,
    token_type: data.token_type || 'bearer',
    expires_at: Date.now() + (Number(data.expires_in) || 3600) * 1000,
    user: data.user || null
  };
}

function notifyExpired() {
  persistSession(null);
  if (typeof expiredHandler === 'function') {
    try {
      expiredHandler();
    } catch {
      // ignore listener failures
    }
  }
}

export function onAuthExpired(handler) {
  expiredHandler = handler;
}

export function getSession() {
  return currentSession;
}

export function getAccessToken() {
  return currentSession?.access_token || null;
}

export function getCurrentUserId() {
  return currentSession?.user?.id || null;
}

async function doRefresh(refreshToken) {
  const response = await fetch(
    `${SUPABASE_URL}/auth/v1/token?grant_type=refresh_token`,
    {
      method: 'POST',
      headers: {
        apikey: SUPABASE_ANON_KEY,
        'Content-Type': 'application/json'
      },
      body: JSON.stringify({ refresh_token: refreshToken })
    }
  );

  let data;
  try {
    data = await parseResponse(response);
  } catch (error) {
    notifyExpired();
    throw error;
  }

  const next = normalizeAuthPayload(data);
  if (!next.refresh_token) next.refresh_token = refreshToken;
  persistSession(next);
  return next;
}

export async function refreshSession() {
  const session = currentSession;
  if (!session?.refresh_token) {
    notifyExpired();
    throw new Error('Сессия истекла. Войдите снова.');
  }

  if (!refreshPromise) {
    refreshPromise = doRefresh(session.refresh_token).finally(() => {
      refreshPromise = null;
    });
  }

  return refreshPromise;
}

export async function signIn(email, password) {
  const response = await fetch(`${SUPABASE_URL}/auth/v1/token?grant_type=password`, {
    method: 'POST',
    headers: {
      apikey: SUPABASE_ANON_KEY,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({ email: email.trim(), password })
  });

  const data = await parseResponse(response);
  const session = normalizeAuthPayload(data);
  persistSession(session);
  return session;
}

export async function signOut() {
  const session = currentSession;
  if (session?.access_token) {
    try {
      await fetch(`${SUPABASE_URL}/auth/v1/logout`, {
        method: 'POST',
        headers: {
          apikey: SUPABASE_ANON_KEY,
          Authorization: `Bearer ${session.access_token}`
        }
      });
    } catch {
      // Local sign-out must succeed even if the network call fails.
    }
  }
  persistSession(null);
}

export async function restoreSession() {
  currentSession = readStoredSession();
  if (!currentSession) return null;

  if (!currentSession.expires_at || currentSession.expires_at - 60_000 < Date.now()) {
    try {
      await refreshSession();
    } catch {
      persistSession(null);
      return null;
    }
  }

  return currentSession;
}

async function authenticatedHeaders() {
  if (!currentSession?.access_token) {
    throw new Error('Требуется вход в панель.');
  }

  if (currentSession.expires_at && currentSession.expires_at - 60_000 < Date.now()) {
    await refreshSession();
  }

  return {
    apikey: SUPABASE_ANON_KEY,
    Authorization: `Bearer ${currentSession.access_token}`
  };
}

async function request(path, options = {}) {
  const { method = 'GET', body, prefer, headers = {}, retry = true } = options;
  const requestHeaders = { ...(await authenticatedHeaders()), ...headers };

  if (body !== undefined) requestHeaders['Content-Type'] = 'application/json';
  if (prefer) requestHeaders.Prefer = prefer;

  const response = await fetch(`${SUPABASE_URL}${path}`, {
    method,
    headers: requestHeaders,
    body: body === undefined ? undefined : JSON.stringify(body)
  });

  if (response.status === 401 && retry) {
    await refreshSession();
    return request(path, { ...options, retry: false });
  }

  return response;
}

export async function rpc(name, payload = {}) {
  const response = await request(`/rest/v1/rpc/${name}`, {
    method: 'POST',
    body: payload
  });
  return parseResponse(response);
}

export async function select(table, query = '') {
  const suffix = query ? `?${query}` : '';
  const response = await request(`/rest/v1/${table}${suffix}`);
  return parseResponse(response);
}

export async function insert(table, row) {
  const response = await request(`/rest/v1/${table}`, {
    method: 'POST',
    body: row,
    prefer: 'return=representation'
  });
  return parseResponse(response);
}

export async function update(table, query, patch) {
  const response = await request(`/rest/v1/${table}?${query}`, {
    method: 'PATCH',
    body: patch,
    prefer: 'return=representation'
  });
  return parseResponse(response);
}

export async function remove(table, query) {
  const response = await request(`/rest/v1/${table}?${query}`, {
    method: 'DELETE',
    prefer: 'return=representation'
  });
  return parseResponse(response);
}

export async function count(table, query = '') {
  const suffix = query ? `?${query}` : '';
  const response = await request(`/rest/v1/${table}${suffix}`, {
    method: 'HEAD',
    prefer: 'count=exact'
  });

  if (!response.ok) {
    await parseResponse(response);
  }

  const range = response.headers.get('content-range') || '';
  const total = range.split('/')[1];
  if (total && total !== '*') {
    const parsed = Number(total);
    if (Number.isFinite(parsed)) return parsed;
  }

  const rows = await select(table, query);
  return Array.isArray(rows) ? rows.length : 0;
}

export async function adminCapabilities() {
  const data = await rpc('admin_capabilities');
  // The RPC returns a single jsonb object. Some PostgREST/proxy combinations
  // wrap scalar jsonb values in an array, so accept both shapes defensively.
  if (Array.isArray(data)) return data[0] || null;
  return data || null;
}

export function stickerPublicUrl(imageUrl) {
  if (!imageUrl) return '';
  if (/^https?:\/\//i.test(imageUrl)) return imageUrl;
  return `${SUPABASE_URL}/storage/v1/object/public/stickers/${String(imageUrl).replace(/^\/+/, '')}`;
}
