# Marketing site

Static, dependency-free landing page for Cipher Talk. RU is the default
language; the English version lives in `en/`. No build step, no Node.js, no
external fonts or trackers.

## Pages

| Path | Content |
|---|---|
| `index.html` | Russian landing: story, privacy, features, limits, download, roadmap, FAQ |
| `en/index.html` | English landing |
| `privacy.html` | Russian threat model |
| `en/privacy.html` | English threat model |
| `downloads/cipher-talk-preview.apk` | Android UI preview build |
| `releases.json` | Version, size and SHA-256 used by the download block |
| `styles.css`, `app.js` | Styling and progressive enhancement (copy hash, live release data) |

Everything works without JavaScript: the language switch is plain links, the
FAQ uses `<details>`, the mobile menu is CSS-only, and the download block has
static version/hash fallbacks.

## Preview locally

Open `apps/site/index.html` directly, or serve the folder:

```powershell
python -m http.server 8080 --directory apps/site
# http://localhost:8080
```

## Updating the APK

The download is a build artifact. After rebuilding the preview:

```powershell
pwsh apps/android/preview/build.ps1
pwsh apps/site/sync-release.ps1
```

`sync-release.ps1` copies the APK to `downloads/`, writes `releases.json` with
the new SHA-256/size and updates the no-JS fallbacks in both landing pages. Use
`-Rebuild` to do both steps in one command, or `-Apk <path> -Version <version>`
for a different artifact.

The preview APK is committed on purpose (25 KB, debug-signed, no secrets) so the
site is deployable from git. Real release builds should be published through
GitHub Releases or object storage instead.

## Deploy

The folder is fully static. Point Vercel, Netlify, Cloudflare Pages or GitHub
Pages at `apps/site` with no build command and no output directory.

`robots.txt` and `sitemap.xml` use `https://cipher.talk` as the intended domain.
Replace it with the real domain before going public, and add an absolute
`og:url`/`og:image` if social previews are needed.

## Design

Dark graphite palette with a green accent, system font stack, CSS-only phone
mockup, responsive from 320 px to 2560 px. The APK download is clearly labelled
as a static UI preview, not a working messenger.
