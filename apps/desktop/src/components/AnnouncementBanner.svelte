<script>
  // Тонкая полоса с самым важным активным объявлением.
  import { createEventDispatcher } from 'svelte';
  import { bannerAnnouncement, dismissAnnouncement } from '../stores/announcements.js';
  import Icon from './Icon.svelte';

  const dispatch = createEventDispatcher();

  const KIND_LABEL = {
    maintenance: 'Тех. работы',
    update: 'Обновление',
    incident: 'Инцидент',
    info: 'Новость'
  };

  const KIND_ICON = {
    maintenance: 'settings',
    update: 'refresh',
    incident: 'alert',
    info: 'info'
  };

  $: item = $bannerAnnouncement;
</script>

{#if item}
  <div class="announce-banner kind-{item.kind}" role="status">
    <span class="announce-icon"><Icon name={KIND_ICON[item.kind] ?? 'info'} size={15} /></span>
    <div class="announce-text">
      <strong>{KIND_LABEL[item.kind] ?? 'Объявление'} · {item.title}</strong>
      <span>{item.body}</span>
    </div>
    <button class="announce-open" on:click={() => dispatch('open')}>Подробнее</button>
    <button
      class="announce-close"
      on:click={() => dismissAnnouncement(item.id)}
      aria-label="Скрыть объявление"
      title="Скрыть"
    >
      <Icon name="close" size={14} />
    </button>
  </div>
{/if}
