# Getting jtblion.top to show up for "FynPlay Pro" on Google

The website is built to be found for "FynPlay Pro", "FynPlay", "FynPlay Pro APK" and each game name:

- The brand name is in the page title, the H1, the meta description and Open Graph tags.
- Structured data (JSON-LD) covers Organization, WebSite, MobileApplication and FAQ, with alternate spellings (FynPlay, Fyn Play Pro, FinPlay Pro).
- There are 12 crawlable game pages (`/games/<id>/`), each with its own title, description, VideoGame schema and breadcrumb.
- `sitemap.xml` lists the home page and all 12 game pages with images. `robots.txt` points to it.
- There is a custom `404.html` (noindex).

**Google only shows a site after it has crawled and indexed it.** A new domain can take a few days to a few weeks. Nobody can guarantee a #1 position, but because "FynPlay Pro" is a unique name, an indexed official site usually ranks first for it.

## 1. Upload the website

Upload everything inside `website/` to the web root of **jtblion.top**, so these work:

- https://jtblion.top/
- https://jtblion.top/games/badminton/
- https://jtblion.top/sitemap.xml
- https://jtblion.top/robots.txt

On Apache or cPanel, add this line to `.htaccess` to use the custom 404 page:

```
ErrorDocument 404 /404.html
```

On Nginx, add `error_page 404 /404.html;` instead.

## 2. Verify the site in Google Search Console (most important)

1. Open https://search.google.com/search-console and sign in with your Google account.
2. Click **Add property**.
   - **Domain** (recommended): enter `jtblion.top`. Google gives you a TXT record; add it in your domain/DNS panel and click Verify.
   - **URL prefix**: enter `https://jtblion.top/`, choose **HTML tag**, and copy the `<meta name="google-site-verification" ...>` tag. Paste it into `index.html` where the comment *"Google Search Console: paste your verification tag here"* is, upload the file again, then click Verify.
3. Go to **Sitemaps**, enter `sitemap.xml` and click Submit.
4. Go to **URL inspection**, paste `https://jtblion.top/` and click **Request indexing**. Repeat for a few game pages.

Do the same in Bing Webmaster Tools (https://www.bing.com/webmasters). It can import the site straight from Search Console.

## 3. Help Google trust the site (links that point to it)

- Put `https://jtblion.top/` in your Telegram channel or group description and in pinned posts.
- Create a Facebook page, YouTube channel and TikTok named **FynPlay Pro** and add the website link to each profile. Post gameplay clips with the link.
- Use the same name everywhere: **FynPlay Pro**.
- Inside the app, the About/Share screen can link to https://jtblion.top/.

## 4. Check progress

- After a few days, search Google for `site:jtblion.top`. If pages are listed, the site is indexed.
- In Search Console, check **Pages** (what is indexed) and **Performance** (which searches show the site).

## Reviews — please keep them real

The reviews section on the home page stays as a "Share your experience" card until you add reviews to `window.FP_REVIEWS` in `js/i18n.js`:

```js
window.FP_REVIEWS = [
  { name: "Rahim, Dhaka", rating: 5, date: "2026-12-10",
    text: "Exact words the user sent", text_bn: "ইউজারের পাঠানো লেখা",
    photo: "assets/reviews/rahim.webp" }   // photo optional, only with permission
];
```

Only add reviews that real users actually sent, and only with their permission. Made-up reviews mislead visitors, and Google's spam policies can demote a site for them. Do not add "Review" or "AggregateRating" structured data unless the ratings are real.
