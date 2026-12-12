export function humanError(error, fallback = 'Не удалось выполнить действие') {
  const raw = String(error?.message ?? error ?? '').trim();
  const text = raw.toLowerCase();

  if (!raw) return fallback;

  if (text.includes('invalid login credentials') || text.includes('invalid_grant')) {
    return 'Неверный email или пароль.';
  }
  if (text.includes('email not confirmed')) {
    return 'Email ещё не подтверждён. Подтвердите адрес и попробуйте снова.';
  }
  if (text.includes('authentication required') || text.includes('jwt expired')) {
    return 'Сессия истекла. Войдите снова.';
  }
  if (
    text.includes('insufficient privilege') ||
    text.includes('admin only') ||
    text.includes('permission denied') ||
    text.includes('row-level security') ||
    text.includes('42501') ||
    text.includes('http 403')
  ) {
    return 'Недостаточно прав для этого действия.';
  }
  if (text.includes('owner')) {
    return 'Действия с владельцем запрещены.';
  }
  if (text.includes('target role is not lower')) {
    return 'Нельзя действовать на равного или более старшего участника команды.';
  }
  if (text.includes('rate limit') || text.includes('too many requests')) {
    return 'Слишком много запросов. Подождите немного и повторите.';
  }
  if (
    text.includes('failed to fetch') ||
    text.includes('networkerror') ||
    text.includes('load failed') ||
    text.includes('connection refused') ||
    text.includes('timed out')
  ) {
    return 'Нет соединения с сервером. Проверьте интернет и повторите.';
  }
  if (text.includes('duplicate key')) {
    return 'Такая запись уже существует.';
  }
  if (text.includes('violates check constraint')) {
    return 'Данные не прошли проверку. Проверьте заполнение полей.';
  }
  if (text.includes('null value in column')) {
    return 'Заполните обязательные поля.';
  }

  return raw.replace(/^HTTP \d{3}:\s*/i, '') || fallback;
}
