<script>
  // Официальные стикеры рисуем локально (как на Android), UGC — из bucket.
  export let sticker = null;
  export let size = 96;
  export let alt = '';

  const OFFICIAL = {
    hi: { emoji: '👋', from: '#22c55e', to: '#14b8a6' },
    ok: { emoji: '✅', from: '#14b8a6', to: '#0ea5e9' },
    love: { emoji: '❤️', from: '#fb7185', to: '#f43f5e' },
    lol: { emoji: '😂', from: '#fbbf24', to: '#f97316' },
    sad: { emoji: '😢', from: '#60a5fa', to: '#6366f1' },
    angry: { emoji: '😠', from: '#f87171', to: '#dc2626' },
    think: { emoji: '🤔', from: '#a78bfa', to: '#8b5cf6' },
    party: { emoji: '🎉', from: '#f472b6', to: '#a855f7' }
  };

  $: official = sticker?.code ? OFFICIAL[sticker.code] : null;
  $: style = `width:${size}px;height:${size}px;--from:${official?.from ?? '#1f2937'};--to:${official?.to ?? '#111827'}`;
</script>

{#if official}
  <span class="official" style={style} title={alt || sticker?.title || sticker.code}>
    <span aria-hidden="true">{official.emoji}</span>
  </span>
{:else if sticker?.image_url}
  <img
    class="ugc"
    src={sticker.image_url}
    alt={alt || sticker.title || 'Стикер'}
    width={size}
    height={size}
    loading="lazy"
  />
{:else}
  <span class="official placeholder" style={style} title="Стикер">?</span>
{/if}

<style>
  .official {
    display: inline-grid;
    place-items: center;
    border-radius: 22%;
    background: linear-gradient(145deg, var(--from), var(--to));
    box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.35), 0 6px 18px rgba(0, 0, 0, 0.25);
    font-size: calc(52px * var(--font-scale, 1) / 1);
    line-height: 1;
    user-select: none;
  }

  .official span {
    transform: translateY(1px);
  }

  .placeholder {
    color: rgba(255, 255, 255, 0.65);
    font-weight: 700;
  }

  .ugc {
    border-radius: 18%;
    object-fit: cover;
    background: var(--panel-2);
    box-shadow: 0 6px 18px rgba(0, 0, 0, 0.22);
  }
</style>
