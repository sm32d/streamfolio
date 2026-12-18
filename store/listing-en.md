# Google Play listing text (English) — draft

Draft prepared 2026-12-18 against version 1.5.1 (code since changed; recheck before pasting). Facts checked against the code (14 regions in `RegionUtils.kt`, 113 curated feed URLs in `DefaultFeedsConfig.kt`, speeds and sleep timer in `TtsMiniPlayer.kt`). Not yet pasted into Play Console. The publisher count is approximate, hence "100+ feeds".

## Short description (max 80 characters)

```
Private news reader: 14 regions, listen aloud, on-device AI, no ads or tracking
```

(79 characters)

## Full description (max 4000 characters)

```
StreamFolio is a private news app for readers who want real news without the noise. No ads. No accounts. No tracking. No algorithm deciding what you see.

YOUR NEWS, YOUR RULES
Read 100+ feeds from hand-picked publishers across 14 countries, including BBC, Le Monde, SCMP and NHK. Pick your region and the categories you care about: Top Stories, World, Business, Technology, Science, Sports, Health and Entertainment.

GLOBAL COVERAGE
United States, United Kingdom, Singapore, India, Canada, Australia, France, Germany, Hong Kong, South Korea, Japan, Brazil, South Africa and the UAE. Stay local, or follow stories across borders.

READ IT PROPERLY
Open any story in a clean reader, or switch to the publisher's own page. Choose serif or sans-serif type, text size and line spacing. Some sources only publish headlines and links, and those open straight to the original site.

ONE STORY, ONE ENTRY
When several outlets cover the same story, StreamFolio groups them so you see it once, with the other sources listed under it.

LISTEN ON THE GO
Have any article read aloud with your phone's own voice. Build a queue, change the speed from 0.75x to 2x, set a sleep timer, and control playback from your lock screen and notification. Follow along with the words highlighted as they are read.

ON-DEVICE AI (OPTIONAL)
Get a three-point summary of a long article, translate stories into your language, and see topic tags. It all runs on your phone using Gemini Nano and offline language packs, so the text you read is never sent to a server. The first use of each feature downloads a model once. AI summaries need a phone that supports Gemini Nano.

SAVE AND ORGANISE
Bookmark stories into your own collections. Saved stories stay on your phone even after older stories are cleared, and ones you have opened read offline. Search across headlines, sources and topics. Swipe a story to save it, share it or mark it read, and choose what each swipe does.

COMPLETE CONTROL
Reorder the category tabs, switch publishers on or off, and add your own RSS or Atom feeds. Import or export your feed list as OPML, and back up your settings to a file. Add a home screen widget showing the headlines you choose.

PRIVATE BY DESIGN
Your reading history, bookmarks and settings stay on your device. There are no analytics, no ad networks and no account to create.

Light, dark and Material You themes. Free forever.

Questions or feedback? Open Settings and tap Contact Us.
```

(about 2,360 characters)

## Not claimed on purpose

- "Every source is tested to give the full story": some sources are headline-and-link only by design.
- "Nothing is sent to any server": replaced with the never-sent-to-a-server wording for article text, plus the one-time model download.
- Offline reading: the text of a story is stored only once you have opened it (or it was among the newest fetched in the background); saving does not download it, so the listing does not promise offline access to every saved story.
