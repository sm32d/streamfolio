# 11 — Deployment, Operations & Distribution

> **Last verified commit:** `aaac96970daf81cd5d75cf5fa56dfebf2ecb6b48`  
> **Analysis Date:** 2026-08-25  
> **Package Identifier:** `uk.sume.streamfolio`

---

## 1. Distribution Channels

StreamFolio is distributed across three primary channels:

| Channel | Target Audience | Packaging Format | Delivery Mechanism |
| :--- | :--- | :--- | :--- |
| **Google Play Store** | General Public & End Users | Android App Bundle (`.aab`) | Google Play Console ([Store Link](https://play.google.com/store/apps/details?id=uk.sume.streamfolio)) |
| **GitHub Releases** | Power Users / Sideloading | Universal Signed APK (`.apk`) | GitHub Releases ([GitHub Repository](https://github.com/sm32d/streamfolio/releases)) |
| **Marketing Landing Site** | Prospective Users & Legal | Static Web Bundle (HTML/CSS/JS) | Web Host (e.g. GitHub Pages) from `landing/` directory |

---

## 2. Google Play Store Release Operations

### Release Track Strategy

```mermaid
graph LR
    DevBuild["Local Build & Test"] --> Internal["Internal Testing Track<br/>(Immediate Tester Access)"]
    Internal --> Closed["Closed Beta Track<br/>(Pilot User Group)"]
    Closed --> Staged["Staged Production Rollout<br/>(10% -> 25% -> 50% -> 100%)"]
    Staged --> FullProd["Full Production Release"]
```

1. **Internal Testing Track:** Used for validating signed bundles, verifying baseline profiles, and testing foreground service permissions (`FOREGROUND_SERVICE_MEDIA_PLAYBACK`).
2. **Staged Rollout (Recommended):** Deploy new versions to a 10% pilot audience to observe crash logs and bug reports before 100% distribution.

---

## 3. Rollback & Forward-Fix Strategy

### Mobile Binary Rollback Rules
- Google Play Store **does not allow rolling back to a lower `versionCode`**.
- Any critical regression or crash requires a **forward-fix patch**:
  1. Fix the bug on `main`.
  2. Increment `versionCode` using `./update-version.ps1` (e.g. `21` $\rightarrow$ `22`).
  3. Build and publish the patch bundle immediately.

### Database Schema Safety During Rollbacks
- If a user has updated their database to schema version `8` (`MIGRATION_7_8`), rolling back the app binary to a version supporting only schema `7` would cause a SQLite crash unless explicit fallback logic is in place.
- Therefore, all database migrations in [Migrations.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/data/local/Migrations.kt) must maintain backward-compatible column defaults and non-breaking foreign keys.

---

## 4. Landing Page Operations (`landing/`)

> **Refreshing screenshots:** install `assembleDebug` (package `uk.sume.streamfolio.debug`, separate data from the Play copy), turn on SystemUI demo mode for a clean status bar, capture with `adb exec-out screencap -p`, crop to 648px wide JPEGs into `landing/img/`, and re-check the guide against the UI. The Play Store listing set lives in `store/screenshots/` (1080x1920 PNG, captioned); uploading it is done by hand in Play Console. The old `feed_screenshot.png`, `light_search.jpg`, `light_bookmarks.jpg` and `material_you_ai_summary.jpg` were removed.

The repository includes a self-contained marketing website in the `landing/` folder:

```
landing/
├── index.html              # Main marketing and feature showcase page
├── guide.html              # User guide: documentation-style walkthrough of every screen with screenshots (13 sections, sticky contents list, FAQ); styled by guide.css; linked from the navbar, drawer and footer of every page
├── guide.css               # Guide-only styles (contents sidebar, step/figure layout, phone-shot frames, tables, FAQ); loaded by guide.html after index.css
├── img/                    # Real device screenshots (648px-wide JPEG, status bar and nav gesture bar cropped) used by index.html and guide.html. Captured from the debug build on 2026-12-18 with the SystemUI demo-mode status bar (clock 09:41)
├── changelog.html          # Release history and release notes
├── privacy.html            # Privacy policy (100% on-device data guarantee)
├── terms.html              # Terms of service
├── open.html               # Share-link landing page (open in app / download / open in browser); same navbar, drawer, footer and card styling as privacy.html; carries fixed (not per-article) Open Graph/Twitter tags with the StreamFolio logo, so chat apps show a branded link preview; the article title, publisher and icon are filled in by script and are not visible to preview bots
├── 404.html                # Custom not-found page, same shell as open.html (Vercel serves it automatically; uses absolute asset paths so it renders at any URL)
├── vercel.json             # Rewrites /open to /open.html
├── index.css               # Shared styles for every page: tokens (light/dark), self-hosted @font-face, buttons, navbar, drawer, legal/changelog, footer, `.action-card` (open/404)
├── home.css                # Home-page-only styles (hero, privacy ledger, feature stories, steps, quotes, footnotes); loaded by index.html after index.css
├── app.js                  # Theme toggle (URL param > saved choice > OS setting), accessible mobile drawer (Esc, focus trap, aria-expanded), sticky install bar
└── fonts/                  # Self-hosted WOFF2: Newsreader (display) and Public Sans (body). No third-party font requests
```

Design notes (verified against the code, 2026-12-04): the site uses a calm editorial system (warm paper/ink palette, one blue accent, flat surfaces, no gradients, glows or glass). The home page has no waitlist, hero tabs or toast code. The "From the closed beta" quotes on `index.html` are attributed to "Closed beta tester" (no names). Per the project owner they are closed-beta feedback; they are not recorded elsewhere in the repo.

Footer (verified 2026-12-12): every page footer shows "Made with [heart] in Singapore" (`.made-in` in `index.css`) under the copyright line. The heart is inline SVG labelled "heart" and coloured by the `--heart` token, which is used only for this mark. The footer markup is repeated in each HTML file, so change all six together.

### Static Hosting Guide
The `landing/` directory can be deployed directly to any static web host:
```powershell
# Example: Deploying to GitHub Pages or Netlify
# Point the document root to d:/News/landing
```

---

## 5. Link-Only Source Operations (Joho no Todai)

Source list file: [source-config/sources.json](file:///d:/News/source-config/sources.json), served to installed apps from `https://raw.githubusercontent.com/sm32d/streamfolio/master/source-config/sources.json` (the repository is public).

- **Enable:** set `"joho-todai-en": { "enabled": true }`, commit and push to `master`. Installed apps pick it up on their next refresh (the list is downloaded before every refresh; allow a few minutes for `raw.githubusercontent.com` caching). The file currently has it `true`.
- **Withdraw (publisher request):** set `enabled` to `false` (or remove the entry), commit and push. On each device's next refresh with a connection it stops fetching the feed and deletes the cached articles, bookmark-list associations and throttle state from that source. Keep the commit as the record of when withdrawal took effect, and notify the publisher.
- **Do not** rename the repository, the `master` branch or the file path without shipping an app update first; installs would stop seeing changes.
- **Before the first enable:** confirm with the publisher that the version of the app they were promised (link-only handling, 30-minute per-device limit, conditional requests, User-Agent, withdrawal) is the one released.

### Share-link hosting requirements
The site is served by Vercel (a 404 page from Vercel was observed on `/open` before the rewrite existed). `landing/vercel.json` rewrites `/open` to `/open.html`; the Vercel project root directory must be `landing/` for it to apply (Unknown / Requires Confirmation).

`landing/open.html` must be reachable at `https://streamfolio.sume.uk/open` (query `?url=`), and `landing/.well-known/assetlinks.json` (with `landing/.nojekyll` for GitHub Pages) must be served from that host for Android App Links verification. See [07](file:///d:/News/docs/07-frontend-or-client-app.md). Verified on a device: Unknown / Requires Confirmation.
