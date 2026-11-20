# Marketing site

Astro 5 + Tailwind CSS 4, static output, deployed to Vercel. Implemented in
**Stage 10** (`docs/05-plan.md`); this directory is a placeholder until then.

Planned structure:

```
apps/site/
├── astro.config.mjs
├── package.json
├── src/
│   ├── layouts/Base.astro
│   ├── pages/
│   │   ├── index.astro          # ru (default)
│   │   ├── en/index.astro
│   │   ├── privacy.astro        # human-readable threat model
│   │   ├── download.astro       # versions from releases.json
│   │   ├── changelog.astro
│   │   └── faq.astro
│   ├── components/
│   └── content/                 # md collections: changelog, faq
├── public/                      # favicon, OG images
└── src/data/releases.json       # version manifest for download buttons
```

Rationale: ADR-0007. Requirements: `docs/00-spec.md §8`.
