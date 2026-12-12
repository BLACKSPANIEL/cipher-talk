// Человеческие сообщения для ошибок Tauri/PostgREST.
//
// Сырые ответы базы вроде «insufficient privilege: cannot grant this role»
// ничего не говорят пользователю, поэтому переводим самые частые случаи.

export function humanError(error, fallback = 'Не удалось выполнить действие') {
  const raw = String(error?.message ?? error ?? '').trim();
  const text = raw.toLowerCase();

  if (!raw) return fallback;

  if (text.includes('сессия истекла') || text.includes('нужно войти в аккаунт')) {
    // Сессия обнулена в Rust (refresh token отклонён). Сообщаем приложению,
    // чтобы оно вернуло экран входа, и показываем понятный toast.
    try {
      window.dispatchEvent(new CustomEvent('cipher:session-expired'));
    } catch {
      // вне окна — молча
    }
    return 'Сессия истекла — войдите снова.';
  }

  if (text.includes('cannot grant this role')) {
    return 'Нельзя выдать роль не ниже своей. Выберите роль ниже вашего уровня.';
  }
  if (text.includes('target role is not lower')) {
    return 'Этот пользователь не ниже вас по роли — изменить его нельзя.';
  }
  if (text.includes('insufficient privilege')) {
    return 'Недостаточно прав для этого изменения.';
  }
  if (
    text.includes('row-level security') ||
    text.includes('permission denied') ||
    text.includes('42501') ||
    text.includes('http 403')
  ) {
    return 'Недостаточно прав. Войдите под администратором с нужным уровнем доступа.';
  }
  if (text.includes('duplicate key') && text.includes('username')) {
    return 'Этот username уже занят. Выберите другой.';
  }
  if (text.includes('profiles_username_key')) {
    return 'Этот username уже занят. Выберите другой.';
  }
  if (text.includes('profiles_role_check')) {
    return 'Недопустимая роль.';
  }
  if (text.includes('profiles_tier_check')) {
    return 'Недопустимый уровень доступа.';
  }
  if (text.includes('announcements_window_check')) {
    return 'Конец объявления должен быть позже начала.';
  }
  if (text.includes('null value in column')) {
    return 'Не хватает обязательного поля. Проверьте введённые данные.';
  }
  if (
    text.includes('failed to fetch') ||
    text.includes('networkerror') ||
    text.includes('load failed') ||
    text.includes('error sending request') ||
    text.includes('connection refused') ||
    text.includes('timed out')
  ) {
    return 'Нет связи с сервером. Проверьте интернет и повторите попытку.';
  }
  if (text.includes('invalid login credentials')) {
    return 'Неверный email или пароль.';
  }
  if (text.includes('email not confirmed')) {
    return 'Email не подтверждён. Проверьте почту.';
  }
  if (text.includes('user already registered') || text.includes('already been registered')) {
    return 'Аккаунт с таким email уже существует. Войдите.';
  }
  if (text.includes('rate limit') || text.includes('too many requests')) {
    return 'Слишком много попыток. Подождите минуту и повторите.';
  }

  // Убираем технический префикс «HTTP 400: », если он остался.
  return raw.replace(/^HTTP \d{3}:\s*/i, '') || fallback;
}
