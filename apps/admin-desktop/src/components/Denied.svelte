<script>
  import { roleLabel } from '../lib/roles.js';
  import { capabilities, leaveDeniedScreen } from '../stores/session.js';
  import Icon from './Icon.svelte';

  $: role = $capabilities?.role ? roleLabel($capabilities.role) : null;
</script>

<div class="denied-screen">
  <div class="login-glow login-glow-a"></div>
  <section class="login-card denied-card">
    <span class="denied-icon"><Icon name="shield" size={30} /></span>
    <h1>Доступ только для команды</h1>
    <p>
      Этот аккаунт не входит в состав команды Cipher Talk.
      {#if role}Текущая роль: <strong>{role}</strong>.{/if}
    </p>
    <p class="muted">Сессия уже завершена. Войдите под аккаунтом администратора.</p>
    <button class="btn btn-primary btn-block btn-lg" type="button" on:click={leaveDeniedScreen}>
      Войти с другим аккаунтом
    </button>
  </section>
</div>
