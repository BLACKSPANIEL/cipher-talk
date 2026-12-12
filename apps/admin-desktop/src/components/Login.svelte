<script>
  import { APP_VERSION } from '../lib/config.js';
  import { humanError } from '../lib/errors.js';
  import { authBusy, loginWithPassword } from '../stores/session.js';
  import Icon from './Icon.svelte';

  let email = '';
  let password = '';
  let reveal = false;
  let error = '';

  async function submit(event) {
    event.preventDefault();
    error = '';

    if (!email.trim() || !password) {
      error = 'Введите email и пароль.';
      return;
    }

    try {
      const result = await loginWithPassword(email, password);
      if (result?.ok === false && result.reason !== 'not_staff') {
        error = 'Не удалось войти.';
      }
    } catch (err) {
      error = humanError(err, 'Не удалось войти в панель');
    }
  }
</script>

<div class="login-screen">
  <div class="login-glow login-glow-a"></div>
  <div class="login-glow login-glow-b"></div>

  <section class="login-card">
    <div class="login-mark">C</div>
    <p class="kicker">Cipher Talk</p>
    <h1>Панель управления</h1>
    <p class="login-sub">Вход только для участников команды модерации.</p>

    <form class="login-form" on:submit={submit}>
      <label class="field">
        <span>Email</span>
        <input
          type="email"
          autocomplete="username"
          bind:value={email}
          placeholder="you@cipher.talk"
          disabled={$authBusy}
        />
      </label>

      <label class="field">
        <span>Пароль</span>
        <div class="password-row">
          <input
            type={reveal ? 'text' : 'password'}
            autocomplete="current-password"
            value={password}
            on:input={(event) => (password = event.currentTarget.value)}
            placeholder="••••••••"
            disabled={$authBusy}
          />
          <button class="password-toggle" type="button" on:click={() => (reveal = !reveal)} tabindex="-1">
            {reveal ? 'Скрыть' : 'Показать'}
          </button>
        </div>
      </label>

      {#if error}
        <div class="form-error">
          <Icon name="alert" size={16} />
          <span>{error}</span>
        </div>
      {/if}

      <button class="btn btn-primary btn-block btn-lg" type="submit" disabled={$authBusy}>
        {$authBusy ? 'Проверяем…' : 'Войти'}
      </button>
    </form>

    <div class="login-foot">
      <span>Защищённый доступ команды</span>
      <span>v{APP_VERSION}</span>
    </div>
  </section>
</div>
