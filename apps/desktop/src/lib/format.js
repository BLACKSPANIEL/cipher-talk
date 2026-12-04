// Форматирование дат для интерфейса.

export function formatTime(value) {
  if (!value) return '';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '';

  return date.toLocaleTimeString('ru-RU', {
    hour: '2-digit',
    minute: '2-digit'
  });
}

export function formatListTime(value) {
  if (!value) return '';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '';

  const now = new Date();
  const sameDay =
    date.getDate() === now.getDate() &&
    date.getMonth() === now.getMonth() &&
    date.getFullYear() === now.getFullYear();

  if (sameDay) return formatTime(value);

  return date.toLocaleDateString('ru-RU', {
    day: '2-digit',
    month: '2-digit'
  });
}

function sameDay(a, b) {
  return (
    a.getDate() === b.getDate() &&
    a.getMonth() === b.getMonth() &&
    a.getFullYear() === b.getFullYear()
  );
}

/** Подпись для разделителя дней: «Сегодня», «Вчера» или дата. */
export function formatDayLabel(value) {
  if (!value) return '';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '';

  const now = new Date();
  if (sameDay(date, now)) return 'Сегодня';

  const yesterday = new Date(now);
  yesterday.setDate(now.getDate() - 1);
  if (sameDay(date, yesterday)) return 'Вчера';

  return date.toLocaleDateString('ru-RU', {
    day: 'numeric',
    month: 'long',
    ...(date.getFullYear() !== now.getFullYear() ? { year: 'numeric' } : {})
  });
}

/** Возвращает подпись только если день отличается от предыдущего сообщения. */
export function formatDaySeparator(value, previous) {
  if (!value) return '';
  const current = new Date(value);
  if (Number.isNaN(current.getTime())) return '';
  if (previous) {
    const prev = new Date(previous);
    if (!Number.isNaN(prev.getTime()) && sameDay(current, prev)) return '';
  }
  return formatDayLabel(value);
}
