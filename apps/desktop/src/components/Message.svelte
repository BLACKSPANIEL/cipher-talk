<script>
  // Пузырь сообщения. Свои сообщения справа, чужие — слева.
  import { formatTime } from '../lib/format.js';
  import Icon from './Icon.svelte';

  export let message;
  export let mine = false;
</script>

<div class="message-row" class:mine>
  <div class="bubble" class:mine title={formatTime(message.created_at)}>
    {#if !mine && message.sender_name}
      <div class="sender">{message.sender_name}</div>
    {/if}

    <div class="content">{message.content}</div>

    <div class="meta" class:failed={message.failed}>
      <span>{formatTime(message.created_at)}</span>
      {#if message.pending}
        <span class="meta-state">отправка…</span>
      {:else if message.failed}
        <span class="meta-state">не отправлено</span>
      {:else if mine}
        <span class="meta-check"><Icon name="check" size={11} stroke={2.4} /></span>
      {/if}
    </div>
  </div>
</div>

<style>
  .message-row {
    display: flex;
    justify-content: flex-start;
    padding: 1px 0;
    animation: bubble-in 0.22s ease-out both;
  }

  .message-row.mine {
    justify-content: flex-end;
  }

  .bubble {
    max-width: min(560px, 76%);
    background: linear-gradient(180deg, #141f29, #111a22);
    border: 1px solid rgba(255, 255, 255, 0.06);
    border-radius: 18px 18px 18px 6px;
    padding: 9px 13px 7px;
    overflow-wrap: anywhere;
    box-shadow: 0 8px 24px rgba(0, 0, 0, 0.12);
  }

  .bubble.mine {
    background: linear-gradient(180deg, #1a4933, #163b2b);
    border-color: rgba(74, 222, 128, 0.2);
    border-radius: 18px 18px 6px 18px;
  }

  .sender {
    font-size: 11px;
    font-weight: 700;
    color: #86efac;
    margin-bottom: 3px;
  }

  .content {
    white-space: pre-wrap;
    line-height: 1.5;
    font-size: 13.5px;
  }

  .meta {
    display: flex;
    justify-content: flex-end;
    align-items: center;
    gap: 6px;
    margin-top: 4px;
    font-size: 10px;
    color: rgba(232, 238, 244, 0.38);
  }

  .meta.failed {
    color: #f87171;
  }

  .meta-check {
    display: inline-flex;
    color: rgba(134, 239, 172, 0.75);
  }

  @keyframes bubble-in {
    from {
      opacity: 0;
      transform: translateY(6px) scale(0.99);
    }
    to {
      opacity: 1;
      transform: translateY(0) scale(1);
    }
  }

  @media (prefers-reduced-motion: reduce) {
    .message-row {
      animation: none;
    }
  }
</style>
