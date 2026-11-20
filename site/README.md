# Сайт-витрина Cipher Talk

Astro 5 + Tailwind CSS 4, статический вывод. Реализуется на **этапе 8**
(`docs/05-plan.md`), здесь пока только каркас каталога.

Планируемая структура:

```
site/
├── astro.config.mjs
├── package.json
├── src/
│   ├── layouts/Base.astro
│   ├── pages/
│   │   ├── index.astro          # ru (default)
│   │   ├── en/index.astro
│   │   ├── privacy.astro        # человекочитаемая threat model
│   │   ├── download.astro       # кнопки с версиями из releases.json
│   │   ├── changelog.astro
│   │   └── faq.astro
│   ├── components/
│   └── content/                 # md-коллекции: changelog, faq
├── public/                      # favicon, og-изображения
└── src/data/releases.json       # источник версий для кнопок скачивания
```

Обоснование выбора — ADR-0007. Требования — `docs/00-spec.md §8`.
