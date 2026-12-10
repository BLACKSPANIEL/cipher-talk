// Клиент Supabase для панели администрирования.
//
// В браузер попадает только публичный publishable-ключ: он безопасен, потому
// что доступ к данным ограничен RLS-политиками. Service role key здесь
// использоваться не должен ни при каких обстоятельствах.
//
// Значения можно переопределить через PUBLIC_SUPABASE_URL и
// PUBLIC_SUPABASE_ANON_KEY в .env — удобно для локального проекта.

import { createClient } from '@supabase/supabase-js';

// Публичные значения проекта: те же, что встроены в Android- и Windows-клиенты.
const FALLBACK_URL = 'https://xaxqaubpqotzijdmfeol.supabase.co';
const FALLBACK_KEY = 'sb_publishable_sEcc6b6Q0-KWWUfOrWTE5g_V0uI58WE';

function publicValue(value: unknown, fallback: string): string {
  const clean = typeof value === 'string' ? value.trim() : '';
  // Заглушки из .env.example вида <project-ref> не используем.
  return !clean || clean.includes('<') ? fallback : clean;
}

export const supabaseUrl = publicValue(import.meta.env.PUBLIC_SUPABASE_URL, FALLBACK_URL);
export const supabaseKey = publicValue(import.meta.env.PUBLIC_SUPABASE_ANON_KEY, FALLBACK_KEY);

export const supabase = createClient(supabaseUrl, supabaseKey, {
  auth: {
    persistSession: true,
    autoRefreshToken: true,
    detectSessionInUrl: false,
  },
});

export type AnnouncementKind = 'info' | 'maintenance' | 'update' | 'incident';

export interface Announcement {
  id: string;
  title: string;
  body: string;
  kind: AnnouncementKind;
  is_active: boolean;
  starts_at: string | null;
  ends_at: string | null;
  created_by: string | null;
  created_at: string | null;
  updated_at: string | null;
}

export type AdminRole =
  | 'user'
  | 'helper'
  | 'moderator'
  | 'admin'
  | 'super_admin'
  | 'owner';

export interface AdminUser {
  id: string;
  username: string | null;
  display_name: string | null;
  status: string | null;
  tier: string | null;
  role: AdminRole | null;
  is_admin: boolean | null;
  created_at: string | null;
  last_seen_at?: string | null;
}

export interface AdminMetrics {
  users: number;
  conversations: number;
  messages: number;
  announcements: number;
  active_announcements: number;
  staff?: number;
}

export type ReportReason = 'spam' | 'abuse' | 'fraud' | 'other';
export type ReportStatus = 'open' | 'reviewing' | 'resolved' | 'dismissed';

export interface ReportProfile {
  username: string | null;
  display_name: string | null;
  avatar_url: string | null;
}

export interface UserReport {
  id: string;
  reporter_id: string;
  reported_id: string;
  conversation_id: string | null;
  reason: ReportReason;
  details: string | null;
  status: ReportStatus;
  resolution: string | null;
  reviewed_by: string | null;
  reviewed_at: string | null;
  created_at: string | null;
  reporter?: ReportProfile | null;
  reported?: ReportProfile | null;
}

/** Объявление активно сейчас: включено и попадает в окно показа. */
export function isLive(item: Announcement, now = Date.now()): boolean {
  if (!item.is_active) return false;
  const start = item.starts_at ? Date.parse(item.starts_at) : 0;
  const end = item.ends_at ? Date.parse(item.ends_at) : Number.POSITIVE_INFINITY;
  return now >= start && now < end;
}
