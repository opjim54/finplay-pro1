# FynPlay Pro website (jtblion.top)

Static site — no build step needed to deploy. Upload the contents of this folder to the web root.

| File | Purpose |
|---|---|
| `index.html` | The whole page (English text, SEO meta, JSON-LD) |
| `styles.css` | Theme ("Midnight Royal" — same colours as the app) and responsive layout |
| `js/i18n.js` | Bangla translations (`FP_BN`) and the game catalogue used by the game pop-up and spotlight |
| `js/main.js` | Language switch (EN / বাংলা, remembered; `?lang=bn` also works), menu, filters, game pop-up, payout preview, copy buttons |
| `assets/games/*.webp` | Optimised screenshots: `<id>.webp` (1200×675) and `<id>-sm.webp` (640×360) |
| `assets/og-cover.jpg` | Social share image (1200×630) |
| `sitemap.xml`, `robots.txt`, `site.webmanifest` | SEO / install metadata |

The APK link is `https://jtblion.top/app/app.apk` (keep the file at that path on the server).

## Editing text
English lives in `index.html`. Every translatable piece has a `data-i18n="key"` (or `data-i18n-html`) attribute;
put the Bangla text for the same key in `js/i18n.js` → `FP_BN`.

## Adding a game
1. Add `assets/games/<id>.webp` (1200×675) and `<id>-sm.webp` (640×360).
2. Copy one `<article class="game-card">` block in `index.html`, change `data-game`, `data-cat`, image paths and text.
3. Add the game to `FP_GAMES` in `js/i18n.js` (title, subtitle, players, highlights in EN + BN, modes).
4. Update the game count in the hero/meta text and add the image to `sitemap.xml`.

## v3 additions

- **Inside the app slider** (`#inside`) — 10 feature slides (finance, budgets, tools, notes, backup, security, wallet, esports, games, Bangla). Text keys `hl1h…hl10p`.
- **Reviews** (`#reviews`) — shows only real reviews from `window.FP_REVIEWS` in `js/i18n.js`; when empty it shows a "Send a review on Telegram" card.
- **Game pages** — `games/<id>/index.html` for all 12 games (unique title, description, VideoGame + Breadcrumb schema). Game names on the home cards link to them.
- **404.html**, sitemap with 13 URLs, and **SEO_GUIDE.md** (Google Search Console steps).
