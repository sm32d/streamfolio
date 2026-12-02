# 07 — Frontend & Android Client Architecture

> **Last verified commit:** `aaac96970daf81cd5d75cf5fa56dfebf2ecb6b48`  
> **Analysis Date:** 2026-08-25  
> **UI Toolkit:** Jetpack Compose (BOM `2025.10.01`), Material 3 `1.5.0-alpha08` (pinned in `gradle/libs.versions.toml` for Expressive `ToggleButton`; experimental API, may change), Navigation Compose `2.8.2`

---

## 0. High Refresh Rate Handling

[MainActivity.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/MainActivity.kt) calls `requestHighestRefreshRate()` in `onCreate()`, which sets `window.attributes.preferredDisplayModeId` to whichever `Display.Mode` has the highest `refreshRate`. Without this, some OEM display stacks auto-classify third-party app rendering into a refresh-rate category (Android's `FrameRateCategoryRate` mechanism) that maps to less than the display's peak rate even on a 120Hz-capable panel — verified via `adb shell dumpsys display` on a MediaTek device where `high` activity mapped to only 90Hz, capping this app there while system apps reached 120Hz. Setting the preferred display mode explicitly populates the `PRIORITY_APP_REQUEST_BASE_MODE_REFRESH_RATE` vote directly instead of leaving it to that per-device default guess (confirmed via the same `dumpsys` command: `mActiveModeId` moved from the 90Hz mode to the 120Hz one after this change).

---

## 1. Client App Architecture & Navigation Graph

StreamFolio's UI is built entirely using **declarative Jetpack Compose**, governed by Unidirectional Data Flow (UDF). Navigation is orchestrated by `AppNavigation` in [NavRoutes.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/navigation/NavRoutes.kt), a single `NavHost`/`NavController` wrapped entirely in `SharedTransitionLayout` behind one `GlassmorphicNavBar` — Onboarding, Home, Search, Bookmarks, Settings and its 7 sub-pages, `DetailScreen`, and `BookmarkCollectionDetailScreen` are all routes on the same graph. Only the article **thumbnail image** is a `sharedElement` (it flies from its list/card position into the detail hero image); the **title is intentionally not** — interpolating a `Text` between very different font sizes/weights/families either reflows text every animation frame or pops visibly the instant the transition settles, so the title just fades in with the rest of the screen instead.

> **Tried and reverted:** a later change split Settings into a second, separately-mounted `NavHost` outside `SharedTransitionLayout`, since Settings never uses a shared element and paying for `SharedTransitionLayout`'s lookahead layout pass while a Settings screen is active is pure overhead. In practice, Navigation-Compose's `NavHost` isn't designed to be one of several permanently co-mounted siblings: every technique tried to keep two of them alive at once without tearing one down broke something else — conditionally composing/decomposing it destroyed its back-stack entries' lifecycle (blank screen returning to Settings via system back); hiding the inactive one by collapsing its layout size didn't actually stop it from drawing (both surfaces stayed visibly overlapped, from the very first frame, regardless of navigation state — reproduced even on the Onboarding screen); and hiding it by consuming its touch input broke input for the *other*, visible surface too, since Compose's pointer-consumption state is shared across the whole gesture rather than scoped to one subtree (Onboarding's Continue button stopped responding). Given two rounds of that breaking the app on a real device, the split was reverted back to the single-`NavHost` architecture described above. The performance concern it was chasing turned out to be minor compared to the actual bottleneck (see the "Similar Articles Lookup" note below), which is fixed independently of this.

- The list card (`ArticleListItem`, 256×256) and trending carousel (`TrendingCard`, 600×400) requests each set an explicit Coil `memoryCacheKey` of `"thumb_" + article.link`. `DetailScreen`'s hero image (which needs a larger decode to stay sharp at its bigger display size, so it can't just reuse the list's small request as-is) sets `placeholderMemoryCacheKey` to that same key plus `crossfade(true)`, so it paints instantly from whichever thumbnail bitmap is already cached instead of a blank flash, then crossfades to its own higher-resolution decode. All three requests also share the same custom `User-Agent` header (some publishers block the default OkHttp UA).
- The app-wide default Coil `ImageLoader` (used by every `AsyncImage` that doesn't pass its own `imageLoader`) is supplied by [StreamFolioApplication.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/StreamFolioApplication.kt) implementing `ImageLoaderFactory`, registered via `android:name=".StreamFolioApplication"` in `AndroidManifest.xml`. It sets `crossfade(true)` (so every image — favicons, thumbnails, everything — fades in instead of popping), a 25%-of-app-memory memory cache, a 100 MB disk cache, and the same custom `User-Agent` header as above applied globally via an OkHttp interceptor. `SettingsMainScreen`'s promo GIF still builds its own local `ImageLoader` (for GIF decoder support) and is unaffected by this default.

```mermaid
graph TD
    Start([App Launch]) --> OnboardCheck{Completed<br/>Onboarding?}
    OnboardCheck -->|No| OnboardingScreen["OnboardingScreen<br/>(Region, Categories, AI Setup)"]
    OnboardCheck -->|Yes| MainScaffold["Main Scaffold Host<br/>(Material NavigationBar + Floating TTS MiniPlayer)"]

    OnboardingScreen -->|Finished| MainScaffold

    subgraph "Single NavHost (entirely inside SharedTransitionLayout)"
        HomeScreen["HomeScreen<br/>(Hero Trending, Category Pills, Grouped Articles)"]
        SearchScreen["SearchScreen<br/>(Live Search, History Chips, Online News)"]
        BookmarkScreen["BookmarkScreen<br/>(Collection Tiles, Grid/List Mode)"]
        SettingsScreen["SettingsMainScreen<br/>(Hub for Configuration)"]
        SettingsPrefs["SettingsPreferencesScreen"]
        SettingsAi["SettingsAiScreen"]
        SettingsFeeds["SettingsFeedsScreen"]
        SettingsProviders["SettingsProvidersScreen"]
        SettingsReorder["SettingsReorderScreen"]
        SettingsBackup["SettingsBackupScreen"]
        SettingsGestures["SettingsGesturesScreen"]
    end

    MainScaffold --> HomeScreen
    MainScaffold --> SearchScreen
    MainScaffold --> BookmarkScreen
    MainScaffold --> SettingsScreen

    HomeScreen -->|Tap Article| DetailScreen["DetailScreen<br/>(Reader Mode, Web View, AI Summary, Translation)"]
    SearchScreen -->|Tap Article| DetailScreen
    BookmarkScreen -->|Tap Collection| BookmarkDetailScreen["BookmarkCollectionDetailScreen"]
    BookmarkDetailScreen -->|Tap Article| DetailScreen

    SettingsScreen --> SettingsPrefs & SettingsAi & SettingsFeeds & SettingsProviders & SettingsReorder & SettingsBackup & SettingsGestures

    DetailScreen -->|Listen| TtsPlayer["TtsLyricsVisualizer & TtsMiniPlayer"]
```

---

## 2. Screen Specifications & Features

### 1. `HomeScreen` ([HomeScreen.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/screens/HomeScreen.kt))
- **Header & Branding:** StreamFolio brand typography with quick region selector modal.
- **Horizontal Category Pills:** Home shows a scrollable `LazyRow` of Material 3 Expressive `ToggleButton`s (`HomeScreen.kt`; the selected category morphs to a squarer shape and is scrolled into view). Other screens still use `CategoryPill.kt`. The row has a trailing-edge fade (`ui/components/EdgeFade.kt`, `Modifier.fadingEndEdge`). The header date uses 65% `onSurface` for contrast.
- **Hero Trending Card:** High-prominence card showcasing the lead story with image thumbnail and publisher badge.
- **Manage Content category chips:** `SettingsManageContentScreen.kt` uses Material `FilterChip`s: on = tonal primary fill, primary border and a check mark; off = outlined with the category icon. The last remaining category cannot be turned off.
- **Wide windows (adaptive layout):** when `LocalConfiguration.screenWidthDp >= 600` (tablets, landscape phones), `AppNavigation` (`ui/navigation/NavRoutes.kt`) swaps the bottom bar for an `AppNavRail` (`ui/components/GlassmorphicNavBar.kt`) on the start edge, caps the screen column at 720 dp, centres it, and offsets the mini-player and toast by the 80 dp rail. The outer container paints the theme background so the side margins match. Not yet adapted: two-pane list/detail, multi-column feed, window-size-class/posture handling for foldables. Verified only with `adb shell wm size` emulation (1600x2560 at 280 dpi) and a landscape phone, not on a physical tablet.
- **Large font scale:** the Detail top bar is a `Row` (back, Reader/Web toggle, actions) so the toggle cannot overlap the icons at 1.3x; Home publisher labels are 88 dp wide, up to two lines, centred (checked at font scale 1.3).
- **Empty and loading states:** Custom RSS Feeds shows one Add action (the top-bar "+" is hidden until a feed exists; copy: "Add an RSS feed and it appears as its own tab on the Home screen."). `PublisherAvatar` shows the publisher initial (ignoring a leading "The") while the favicon loads and when it fails, so provider rows never show a blank circle. Providers region filter reads "All regions".
- **Region display:** flags are back. `RegionFlagBadge` (`ui/components/RegionFlagBadge.kt`, replaces the earlier two-letter `RegionCodeBadge`) shows the flag emoji, built from the region code's regional-indicator symbols by `flagEmoji(code)`, in a tonal rounded square: in the region picker rows, the Providers region headers, and the Source Region field in Preferences (40 dp). The badge is decorative (hidden from TalkBack); the country name is always shown beside it. `RegionUtils.getFormattedRegionName` still returns the name only. Verified on device (Android, dark): picker and Preferences render the flags correctly; Providers headers and the Onboarding region field were not checked (Onboarding still has no flag). The Reorder screen's live tab preview mirrors the Home category row (first tab filled and squarer, others outlined pills, no icons).
- **Shared sheet shell:** every modal bottom sheet is built on `AppBottomSheet` (`ui/components/AppBottomSheet.kt`), which owns the theme's extra-large top corners, drag handle, navigation-bar and optional IME inset, 24 dp gutters, and one header (40 dp tinted circle icon, 20 sp bold title, optional subtitle; no close button, sheets close by swiping down, tapping the scrim or Back). Its content lambda receives `dismiss { ... }`, which animates the sheet away, runs the action, then calls `onDismissRequest`; scrim/back dismissal calls `onDismissRequest` alone. Sheets using it: Save to Collection, Create/Move collection (`BookmarkScreen.kt`), region picker (`padContent = false`, full-width list), Home long-press actions, Add/Edit Feed, OPML Import (Onboarding and Settings > Backup) and all confirmations. Confirmations (Delete Collection/Feed, Restore Settings, Search "Clear recent searches", TTS "Stop audio playback?") all go through `ConfirmationModalSheet` (stacked pill buttons; secondary/tertiary optional). Dropdown menus use `AppDropdownMenu` (same file: theme `large` shape, surface container, soft shadow, hairline border) in Settings dropdowns, Onboarding, AI language and the TTS speed/sleep menus. Not yet verified on device after the migration: confirmation sheets, region picker, import sheet, light theme, large font, TalkBack.
- **Sheet hardening:** Save to Collection (`SaveToListBottomSheet.kt`) now commits a collection name still typed in the inline field when you tap the primary button (it creates the list, then saves the article to it), caps names at 40 characters, flags a duplicate name inline (case-insensitive) and disables Add. The primary button reads "Save" for an unsaved article, "Done" for a saved one, and a red "Remove from Saved" when every collection is unchecked on an already-saved article. Add/Edit Feed (`SettingsFeedsScreen.kt`, shared `FeedFormFields`) validate the URL inline after the field loses focus: a bare host such as `example.com/feed` is accepted (`UrlSecurityValidator` prepends `https://`), an `http://` link shows "Use an https:// link…", other unsafe links show a generic message; URL is trimmed before validation; fields use a URI keyboard, placeholders instead of example labels, a "Shown as a tab on Home (up to 24 characters)" hint on Tab label, and an explicit Cancel button. The old toast for an invalid URL was removed. Delete Collection (`BookmarkScreen.kt`) states the article count and that articles also in other collections stay there; the destructive option reads "Remove N Articles". Note: the Home long-press "Remove Bookmark" row opens the Save to Collection sheet (it does not remove immediately), so it has no undo; its wording is addressed in a later pass.
- **Quieter pass (long-press sheet and TTS menus):** the Home long-press sheet (`HomeScreen.kt`, private `BottomSheetActionRow`) uses one tonal style: a 36 dp circle in `primary` at 12% with a `primary` icon, 15 sp Medium title, single-line rows (min height 52 dp, no per-row hex colours). Only the two audio rows keep a one-line hint ("After the current article", "At the end of the audio queue"). Icons: Play Next = `SkipNext`, Add to Queue = `PlaylistAdd`, bookmark row = `FolderSpecial` labelled "Save to Collection" (or "Manage Collections" when already saved; it only opens the Save sheet), read toggle = `Done` / `RemoveDone`, Share = `Share`. The TTS speed and sleep-timer menus (`TtsMiniPlayer.kt`) are single-line rows (e.g. "1.25x", "30 min") with the selected row marked by a check; the repeated Speed/Bedtime icons and filler subtitles were removed, "Turn off timer" is kept. The Create Collection sheet subtitle now says "collections" instead of "custom lists". Verified on device (debug, dark) for the long-press sheet only; TTS menus compiled but not yet checked on device; light theme and large font not checked. The swipe action content description in `SwipeableCard.kt` still says "Save Bookmark" (not changed).
- **Adapt pass (region picker, button colours, dark error red):** `RegionPickerModal.kt` opens with the current region scrolled into view (`LaunchedEffect` + `scrollToItem`, target minus two items for context) and its A-Z index is now one 40 dp-wide, full-height strip: tap or drag anywhere on it to jump (letters share the height evenly, haptic on letter change, `contentDescription` "Alphabet index. Tap or drag to jump to a letter."), replacing the 22 dp per-letter targets. Sheet buttons no longer hard-code `Color.White`: `ConfirmationModalSheet` derives its label colour with `contentColorFor(primaryButtonColor)` (`primaryButtonTextColor` is now `Color.Unspecified` by default), and the Add/Edit Feed and OPML import buttons use `onPrimary`. In the dark theme `error` is now `ErrorRedOnDark` (`0xFFFF7B70`, `ui/theme/Color.kt`) with `onError = DarkBackground`, so inline errors, "Remove from Saved" and destructive buttons stay legible on dark navy; the light theme keeps `ErrorRed`. Verified on device (debug, dark): region picker scroll-to-selected and tapping a letter. Not verified on device: dragging the rail, TalkBack, light theme, large font, and the recoloured destructive buttons/inline error in dark. Other `Color.White` uses outside sheets (cards, switches, category pills) were left unchanged.
- **Distill pass (one OPML import sheet):** the duplicated import sheets in `OnboardingScreen.kt` and `SettingsBackupScreen.kt` are now one composable, `ImportFeedsSheet(parsedFeeds, viewModel, onDismiss, onImported)` in `ui/components/ImportFeedsSheet.kt`. It filters out unsafe and already-imported feeds (toast "All feeds in this OPML are already imported!" and dismiss if none remain), lists each OPML folder with a checkbox, its feeds and an editable "StreamFolio Category Tab Name", and calls `viewModel.importCustomRssFeeds`. Callers only supply `onImported`: Onboarding shows its toast and calls `onOpmlImportSuccess()`; Backup & Restore shows the info toast "Feeds imported successfully!". Behaviour and copy are unchanged. The Onboarding region field now also shows the flag (`RegionFlagBadge`, 32 dp). Verified on device (debug, dark): Backup & Restore import of a 3-feed test OPML renders the sheet and Cancel closes it; "Import Selected", the empty-result toast and the Onboarding path were not exercised.
- **Polish pass (sheets):** the Save/Manage Collections sheet lost its close X and `AppBottomSheet`'s `headerAction` parameter was removed (nothing else used it); swipe-down, scrim tap and Back close it like every other sheet. At 1.5x font scale the Home publisher row (`HomeScreen.kt`) now lets each item grow from 88 to 128 dp so names like "Mothership" no longer break mid-word. Checked on device (debug): light theme (long-press and Save sheets) and 1.5x font scale (Home, long-press sheet, Save sheet) are clean. Not checked at large font or in light theme: confirmation sheets, Add/Edit Feed, Create/Move/Delete Collection, region picker, OPML import, TTS menus; TalkBack not checked.
- **Polish pass (light/dark):** the Home feed list fades its top 12 dp (`Modifier.fadingTopEdge`, `ui/components/EdgeFade.kt`) so cards tuck under the pinned category row instead of being cut by a hard line; the Saved collection grid uses the same 24 dp side margin as other screens; Search placeholder, subtitle and section headings were raised to at least 60-75% `onSurface` for contrast on the light theme.
- **Collapsing Home header:** the "StreamFolio" title and date row hides (expand/shrink + fade) once the active category feed is scrolled past ~120 px and returns when it is back at the top; the category row stays pinned. Status-bar inset is applied on the Home column, not the header.
- **Expressive theme:** `NewsTheme` (`ui/theme/Theme.kt`) wraps content in `MaterialExpressiveTheme` with `MotionScheme.expressive()` (springier component animation) and a rounder shape scale (`AppShapes`: 8/12/16/20/28 dp). Components that use default shapes pick it up; screens that hardcode `RoundedCornerShape` are unchanged. Requires the experimental opt-in `ExperimentalMaterial3ExpressiveApi`.
- **Listen now:** the audio shortcut on article cards is a headphones icon, not a play triangle (critique N1: a ▶ on every photo read as video). In the feed, Search and Saved lists it is a 26 dp dark badge in the thumbnail's bottom-right corner inside a 48 dp touch target (content description "Listen now"); on the Trending card it is the filled primary button. It starts the article in the audio player.
- **Read state:** a read article keeps full-strength thumbnail and metadata; only the headline is softened (65% opacity, medium weight) and a small check mark follows the reading time. Date and reading time use 60% opacity so they stay legible.
- **Article Feed & Swipe Actions:** Rendered via `LazyColumn` using `SwipeableCard.kt` supporting left/right swipe gestures (customizable: bookmark, share, mark as read).
- **Story Grouping:** Multi-source coverage clustered into collapsible secondary stories (`groupSimilarStories`).
- **Feedback & States:** Pull-to-refresh, animated `SkeletonLoader.kt`, `OfflineIndicator.kt` banner, and Otter mascot empty states.

---

### 2. `DetailScreen` ([DetailScreen.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/screens/DetailScreen.kt))
- **Dual Reading Modes:**
  - **Clean Reader Mode:** Distraction-free text view rendered using Jsoup extracted HTML, customizable font family (`sans_serif`/`serif`), font size slider (12sp–30sp), and line height.
  - **Embedded Web Mode:** Full webview for rich media or interactive paywalled articles.
  - **Web Mode load failures:** the raw WebView error text (e.g. `net::ERR_ADDRESS_UNREACHABLE`) is never shown. A friendly state appears instead: "You're offline" (device has no network, per `NetworkMonitor`) or "Couldn't load this page" (online but the page failed), with a **Try again** button. The page reloads automatically when connectivity returns. Because WebView only reports fast network failures, a page that has made no progress (below 15%) after 20 seconds is also shown as failed (covers a VPN or network that accepts connections but passes no traffic). The web area uses `weight(1f)` + `clipToBounds()` so it stays below the header.
  - **Link-only sources** (e.g. Joho no Todai): the Reader/Web tab switcher is hidden and the screen opens directly in Web Mode; Listen, queue, AI summary and Translate are unavailable (see [ADR-006](file:///d:/News/docs/14-decisions-and-known-limitations.md)).
- **On-Device AI Summary:** Triggers Gemini Nano inference, displaying bulleted key takeaways in an interactive sheet.
- **ML Kit Translation:** Translates headline and body in real-time, displaying source and target language badges.
- **Article actions (Save / Share / Translate):** icon buttons at the right end of the byline row (publisher, time, read time), where they sit with the other "about this article" controls. The same actions repeat as text buttons after the last paragraph, and in **Web View** Save and Share replace the Aa/queue icons in the top bar. There is no bottom bar, so nothing floats over the article (critique F2; a floating pill and then a full-width button bar were both tried and removed). Save shows a filled bookmark once saved and still opens the collection sheet. Translate appears only when translation applies and shows a spinner while running. Handlers (`saveArticle`, `shareArticle`, `toggleTranslate`) are defined once in `DetailScreen` and shared by all three placements.
- **Audio Toolbar:** Immediate launch of TTS speech engine for current article text.
- **"Also Covered By" Panel:** Collapsible list of other sources reporting the same story, reusing the `groupId` already computed at ingest time (see [Flow 1](file:///d:/News/docs/01-architecture.md) in `01-architecture.md`) via a single indexed lookup — `NewsViewModel.loadSimilarArticles()` is deliberately deferred until the shared-element open animation finishes (`animatedVisibilityScope.transition.isRunning`), so it never competes with that transition.

---

### 3. `SearchScreen` ([SearchScreen.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/screens/SearchScreen.kt))
- **Search Bar:** Real-time query input with clear button and a static placeholder ("Search headlines, sources, topics"). The old typewriter placeholder was removed (critique F7: clipped mid-word, noisy for screen readers). The Trending Topics chip row fades at its right edge (`Modifier.fadingEndEdge`).
- **Recent Searches:** Horizontally scrollable chip row of previous queries (persisted up to 10 entries).
- **Hybrid Search Engine:**
  - Fast local Room database search (`LIKE %query%`).
  - Online Google News search query integration (`searchNewsOnline()`) fetching live web results.

---

### 4. `BookmarkScreen` & `BookmarkCollectionDetailScreen`
- **Multi-Collection Organization:** Displays default `"Saved"` collection alongside custom user-created lists.
- **Layout Switching:** Toggle between 2-column grid tiles (`CollectionGridCard`) and compact list rows (`CollectionListRow`).
- **Collection Management:** Create, rename, delete collections, with safe reassignment of articles into the default list upon deletion.
- **Naming:** the page header reads "Saved" (matching the `GlassmorphicNavBar` tab label and the default list's own name) — it previously said "Bookmarks", inconsistent with the rest of the save/collection terminology used everywhere else in the app.
- **Default-collection covers:** `CollectionGridCard` never shows an article photo for default collections (`isDefault`); it uses the brand gradient plus a 40% black scrim so white text stays readable on pale Material You primaries (critique F4). Custom collections still use the latest thumbnail.
- **Card colors:** `CollectionGridCard`'s empty-state gradient (no preview thumbnail yet) uses the saturated `primary`/`secondary` brand colors, not their `*Container` counterparts — this card renders a plain white icon/badge/text directly on top, which needs a vivid background for contrast. `primaryContainer`/`secondaryContainer` are intentionally pale tints in light theme (correct for a subtle highlight elsewhere, e.g. `SaveToListBottomSheet`'s selected-row background), and washed the card out to near-invisibility against the equally pale light-theme page background when used here.

---

### 5. Settings Modular Sub-Pages (`ui/screens/settings/`)

Sub-screens open directly on their top app bar and controls; the former "hero" banners ("... Hub", "... Engine") were removed (critique F3). Renamed jargon: "Storage & off-lining" is now "Saved articles"; "curation channels" is "topics, publishers and tab order". Swipe-gesture selectors show "Swipe left to" / "Swipe right to" labels.

| Screen File | Configuration Scope |
| :--- | :--- |
| [SettingsMainScreen.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/screens/settings/SettingsMainScreen.kt) | Navigation hub with a **Search settings** field (filters the static in-file `settingsSearchIndex` by title, subtitle, keywords and screen name, and deep-links to the sub-screen; add an entry there when adding a setting), version info, contact links. |
| [SettingsPreferencesScreen.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/screens/settings/SettingsPreferencesScreen.kt) | Language, region, dynamic colors toggle, story grouping toggle. |
| [SettingsAiScreen.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/screens/settings/SettingsAiScreen.kt) | Master AI toggle, Gemini Nano AICore status check, translation & smart tags settings. |
| [SettingsFeedsScreen.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/screens/settings/SettingsFeedsScreen.kt) | Custom RSS feed additions, URL validation, OPML import and export. |
| [SettingsProvidersScreen.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/screens/settings/SettingsProvidersScreen.kt) | Enable/disable individual curated news publishers per category and cross-region. |
| [SettingsReorderScreen.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/screens/settings/SettingsReorderScreen.kt) | Drag-and-drop / arrow reordering of category tabs. |
| [SettingsBackupScreen.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/screens/settings/SettingsBackupScreen.kt) | Export application state to JSON, restore from JSON file with validation. |
| [SettingsGesturesScreen.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/screens/settings/SettingsGesturesScreen.kt) | Customize swipe-left and swipe-right card gesture actions. |

---

## 3. Core Shared UI Components

| Component | File Path | Architectural Responsibility |
| :--- | :--- | :--- |
| **`GlassmorphicNavBar`** | [GlassmorphicNavBar.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/components/GlassmorphicNavBar.kt) | Standard Material 3 `NavigationBar` (opaque `surface` container, system-inset aware, pill active indicator). The name is historical: it was a floating glass pill until the Dec 2026 design critique (finding F1: it covered list content). Scrolling screens keep ~120 dp bottom padding; `NavRoutes.kt` offsets the TTS mini player and bookmark toast (88 dp) above it. |
| **`TtsMiniPlayer`** | [TtsMiniPlayer.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/components/TtsMiniPlayer.kt) | Floating audio player bar with scrub progress, speed picker (0.5x–3.0x), and sleep timer. |
| **`TtsLyricsVisualizer`** | [TtsMiniPlayer.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/components/TtsMiniPlayer.kt#L550) | Full-screen Apple Music-style lyrics visualizer with real-time sentence/paragraph highlighting. |
| **`PublisherAvatar`** | [PublisherAvatar.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/components/PublisherAvatar.kt) | Publisher fallback badge rendering 2-letter initials with deterministic palette hashing. The initial is centred both when no logo exists and when a logo fails to load. Link-only sources always show the initial (no favicon request). |
| **`BookmarkToastBanner`** | [BookmarkToastBanner.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/components/BookmarkToastBanner.kt) | Animated bottom banner with "Undo" action dispatching `ToastEvent`. |

---

## 4. Design System, Theming & Tokens

The application design system is defined in `ui/theme/` and mirrored in `design_system/`:

- **Primary Colors:** Cobalt Blue (`#1E88E5`), Navy Surface (`#0E1A33`), Deep Background (`#060D1E`), Cyan Accent (`#00B0FF`).
- **Container/outline tones:** [Theme.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/theme/Theme.kt)'s `darkColorScheme()`/`lightColorScheme()` calls explicitly set `primaryContainer`/`onPrimaryContainer`/`secondaryContainer`/`onSecondaryContainer`/`tertiaryContainer`/`onTertiaryContainer`/`outline`/`outlineVariant` (defined in [Color.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/theme/Color.kt)) in the same blue family as the rest of the brand palette. Compose Material3's `darkColorScheme()`/`lightColorScheme()` factories silently default any slot you don't pass to the stock M3 baseline **purple** palette — since these container/outline slots were never set, selected-row backgrounds (e.g. `SaveToListBottomSheet`'s checked list row, using `colorScheme.primaryContainer`) and various card borders across `BookmarkScreen` and the Settings screens rendered purple/gray instead of on-brand blue, verified visually against a real device before and after.
- **Dynamic Theming:** Supports Android 12+ Material You Dynamic Color extraction when `useDynamicColors` is toggled — note dynamic color derives its own full tonal palette from the device wallpaper and is unaffected by the container/outline fix above, which only applies to the static `DarkColorScheme`/`LightColorScheme`.
- **Typography:** Custom `Roboto Flex` / `Roboto Serif` scale spanning `display` (34sp), `brand` (28sp), `card-title` (16sp), down to `nano` (9sp).
- **Corner Radii:** Strict hierarchy — Chrome pills (32dp), Cards (20–24dp), Chips/Buttons (12–16dp), Micro badges (6–8dp).

## Share Links and App Links (added 2026-10-23)

- Sharing an article (Home swipe action, Home long-press menu, `DetailScreen` share button) builds its text with `ShareLinks.buildShareText()` in [ShareLinks.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/util/ShareLinks.kt): the title, `Read more: https://streamfolio.sume.uk/open?url=<url-encoded https article URL>`, and `Get StreamFolio: <Play Store URL>`. The article's own URL is no longer shared directly.
- `MainActivity` declares a `VIEW` intent filter (`autoVerify="true"`, `https`, host `streamfolio.sume.uk`, `pathPrefix /open`). `handleArticleIntent()` takes the article URL from the widget `article_url` extra or, failing that, `ShareLinks.parseArticleUrl(intent.data)`, and passes it through `UrlSecurityValidator.normalizeToHttps` into `setPendingArticleUrl` (opens `DetailScreen`).
- Without the app, or when Android does not auto-open the link, the browser loads [landing/open.html](file:///d:/News/landing/open.html): "Download StreamFolio" (Play Store), "Open in browser" (the original article), and on Android "Open in StreamFolio" (an `intent://` URI scoped to package `uk.sume.streamfolio`, falling back to the Play Store).
- **Direct app opening:** [landing/.well-known/assetlinks.json](file:///d:/News/landing/.well-known/assetlinks.json) lists package `uk.sume.streamfolio` with two SHA-256 certificate fingerprints: the Play app signing key (supplied by the maintainer, Unknown / Requires Confirmation) and the key that signs locally built APKs such as `app/release/streamfolio_v1.3.4.apk` (read with `apksigner verify --print-certs`, starts `C2:C5:6D`). `landing/.nojekyll` makes GitHub Pages serve the `.well-known` folder. The site must be deployed and the app reinstalled/updated before Android marks the link `verified` (check: `adb shell pm get-app-links uk.sume.streamfolio`). Until verified, Android 12+ shows the web page and the "Open in StreamFolio" button is the route into the app. Hosting must also serve `/open` as `open.html`: the site is on Vercel, where [landing/vercel.json](file:///d:/News/landing/vercel.json) rewrites `/open` to `/open.html` (assumes the Vercel project root is `landing/` — Unknown / Requires Confirmation). Not tested on a device.
