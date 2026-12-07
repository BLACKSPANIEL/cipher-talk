// Публичные новости сайта.
//
// Источник тот же, что у баннера в клиентах: таблица announcements.
// RLS отдаёт anon только активные записи в окне показа, поэтому фильтры
// на сайте нужны лишь для порядка и лимита. Если сеть недоступна во время
// сборки, страница остаётся рабочей и показывает пустой список.

import { createClient } from '@supabase/supabase-js';
import { supabaseKey, supabaseUrl, type Announcement } from './adminSupabase';

export async function getNews(limit = 30): Promise<Announcement[]> {
  try {
    const client = createClient(supabaseUrl, supabaseKey, {
      auth: { persistSession: false, autoRefreshToken: false },
    });

    const { data, error } = await client
      .from('announcements')
      .select('*')
      .eq('is_active', true)
      .lte('starts_at', new Date().toISOString())
      .order('starts_at', { ascending: false })
      .limit(limit);

    if (error) return [];
    return (data ?? []) as Announcement[];
  } catch {
    return [];
  }
}
