# 09 — Testing & Quality Assurance Strategy

> **Last verified commit:** `aaac96970daf81cd5d75cf5fa56dfebf2ecb6b48`  
> **Analysis Date:** 2026-08-25

---

## 1. Testing Strategy & Directory Structure

StreamFolio implements a dual-tier testing structure leveraging standard Android testing frameworks:

```
app/src/
├── test/java/uk/sume/news/             # Local JVM Unit Tests (Runs without device/emulator)
│   ├── BackupHelperTest.kt             # JSON backup serialization, deserialization & preference mutation
│   ├── DefaultFeedsTest.kt             # Live network feed verification & cleartext redirect audit
│   └── ExampleUnitTest.kt              # Baseline smoke test
└── androidTest/java/uk/sume/news/      # Instrumented Device Tests (Requires physical device or AVD)
    ├── ExampleInstrumentedTest.kt      # Android context & package verification
    └── MigrationTest.kt                # Room migrations 5→9 against exported schemas (app/schemas)
```

Additional JVM test files (added 2026-12-11): `LinkOnlySourcesTest.kt` (see section 5), `UrlSecurityValidatorTest.kt` (SSRF URL/IP/DNS rules), `SsrfProtectionInterceptorTest.kt` (MockWebServer, `testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")`), `RssParserTest.kt` (RSS 2.0, Atom, malformed/empty/sitemap input, XXE, OPML, `sample_xml/` fixtures), `SizeLimitTest.kt` (response and import size limits, including a gzip bomb), `HttpsRedirectInterceptorTest.kt` (HTTP redirect upgrade).

---

## 2. Test Execution Guide

All test commands should be executed from the **project root directory** (`d:/News`):

### Running Unit Tests

```powershell
# Run full unit test suite
./gradlew testDebugUnitTest

# Run BackupHelper serialization test suite only
./gradlew testDebugUnitTest --tests "uk.sume.news.BackupHelperTest"

# Run curated feed validation test suite (Requires active internet connection)
./gradlew testDebugUnitTest --tests "uk.sume.news.DefaultFeedsTest"

# Offline run, as CI does: skips the three live-network DefaultFeedsTest tests
./gradlew testDebugUnitTest -PskipLiveFeedTests
```

Last full offline run (2026-12-11, `-PskipLiveFeedTests`): 44 tests, 0 failures. On 2026-12-14, after the AGP 9.5.3 upgrade: 46 tests, 0 failures, `lintDebug` passed, and `MigrationTest` passed on a device (3 tests). After the security fixes later that day: 60 tests including the live feed tests, 0 failures, `lintDebug` passed and `assembleRelease` built.

The `rc` build was then run on a CPH2651 (2026-12-14). It found a crash on opening an article, caused by R8 and fixed with a keep rule ([10](file:///d:/News/docs/10-ci-cd-and-release.md)). After the fix: onboarding with the Hong Kong region and its feeds, Reader, Web View, a shared link, Listen, saving to a collection, the Search screen, and the OPML and backup size limits worked. A second pass the same day also worked on that build: offline translation (English to French), an on-device AI summary (Gemini Nano; the summary was in English although the target language was French) and Export Settings (the JSON kept its field names). Restoring that export and Export OPML were not exercised. Unit tests and lint do not cover minification, so repeat this on a device before a release.

### Running Migration Tests (device or emulator)

```powershell
./gradlew connectedDebugAndroidTest
```

`MigrationTest` passed on a CPH2651 device on 2026-12-14 (3 tests), on AGP 9.5.3 with Room 2.8.5. `room-testing` 2.8.5 needs `kotlinx-serialization` 1.8.1, so `app/build.gradle.kts` raises it with a `debugImplementation` constraint; without it the tests fail with `AbstractMethodError`.

> `connectedDebugAndroidTest` uninstalls the app under test afterwards, which wipes the debug app's data. To keep it, install only the test APK and run it directly:
>
> ```powershell
> ./gradlew assembleDebugAndroidTest
> adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
> adb shell am instrument -w -e class uk.sume.news.MigrationTest uk.sume.streamfolio.debug.test/androidx.test.runner.AndroidJUnitRunner
> ```

Exported schemas are exposed to it through `sourceSets.androidTest.assets` in `app/build.gradle.kts`.

### Running Instrumented UI Tests

```powershell
# Run instrumented tests on an attached Android device or emulator
./gradlew connectedDebugAndroidTest
```

### Running Android Lint & Code Quality Gates

```powershell
# Execute Android Lint static code analysis
./gradlew lintDebug

# Reports generated at: app/build/reports/lint-results-debug.html
```

`app/lint-baseline.xml` (added 2026-12-11) records the findings that existed then (4 errors, 117 warnings, 8 hints, none fixed), so `lintDebug` and CI fail only on new issues. The recorded errors are in `SettingsProvidersScreen.kt:70` (StateFlow `.value` in composition), `NavRoutes.kt:105` (unused Scaffold padding) and `streamfolio_widget*.xml:49` (`android:tint` vs `app:tint`); they are real and still to fix. Regenerate with `./gradlew updateLintBaseline`.

---

## 3. Existing Test Suites Analysis

### 1. `BackupHelperTest.kt` ([BackupHelperTest.kt](file:///d:/News/app/src/test/java/uk/sume/news/BackupHelperTest.kt))
- **Scope:** Verifies the complete state round-trip serialization and deserialization.
- **Mocking:** Uses an in-memory `MockSharedPreferences` and `MockContext` without Robolectric or framework dependencies.
- **Assertions:**
  - Verifies custom preferences (AI enabled, custom swipe actions) correctly serialize into JSON.
  - Verifies JSON structure contains `preferences`, `custom_feeds`, and `articles` arrays.
  - Confirms state mutation and subsequent restoration via `applyPreferences`.

### 2. `DefaultFeedsTest.kt` ([DefaultFeedsTest.kt](file:///d:/News/app/src/test/java/uk/sume/news/DefaultFeedsTest.kt))
- **Scope:** Live HTTP test validating all curated news feeds across all 14 regions (link-only publishers are skipped by the live network tests via `liveTestProviders()`; they are still covered by the offline publisher-mapping test) (`US`, `GB`, `SG`, `IN`, `CA`, `AU`, `FR`, `DE`, `HK`, `KR`, `JP`, `BR`, `ZA`, `AE`).
- **Validations:**
  - `allDefaultFeedsShouldReturnArticles`: Asserts every feed is reachable and returns $\ge 1$ parsed article.
  - `noFeedShouldRedirectToCleartextHttp`: Lists HTTPS feeds that redirect to HTTP. Informational only: the app upgrades those redirects to HTTPS, and `allDefaultFeedsShouldReturnArticles` fails if the upgraded address does not work.
  - `noFeedShouldBeEmpty`: Asserts XML parser extracts valid headlines from each feed.
  - `allFeedsShouldHavePublisherMapping`: Asserts every curated feed URL maps to a human-readable publisher title.

---

## 4. Untested Critical Paths & Recommended Test Backlog

The following critical application paths currently lack automated unit test coverage:

| Target Component | Untested Behavior | Recommended Test Implementation | Priority |
| :--- | :--- | :--- | :--- |
| ~~`UrlSecurityValidator`~~ | **Covered** by `UrlSecurityValidatorTest` and `SsrfProtectionInterceptorTest` (IPv4/IPv6 literals, shorthand hosts, DNS filter, loopback block). Redirects from an allowed host to a blocked one are covered (2026-12-14) by injecting the address check and using `127.0.0.1` / `127.0.0.2` (needs `127.0.0.2` bindable: Linux and Windows, not default macOS). | — | Done |
| ~~`RssParser`~~ | **Covered** by `RssParserTest` (RSS 2.0, Atom, truncated/empty/sitemap input, XXE, OPML, fixtures). `OpmlHelper` (uses `android.util.Xml`) is not covered. | — | Done |
| **`Room Migrations`** | `MigrationTest` (instrumented) covers 5→6, 5→9 with data retention, and 8→9. Passed on a device 2026-12-14. Migrations 6→7 and 7→8 are only exercised as part of 5→9. | Add single-step tests for 6→7 and 7→8. | **Low** |
| **Link-only withdrawal purge** | `purgeLinkOnlySource` / `refreshSourceConfigIfDue` have no automated test; not tested end to end against the live `sources.json` URL. | Inject the HTTP client and DAOs so the purge can be unit tested; manual test by flipping `enabled` on a throwaway branch URL. | **Medium** |
| **`TtsPlaybackManager`** | Audio playlist queue restoration from Room DB across process death. | Unit test verifying queue indexing and links JSON deserialization. | **Medium** |
| **`NewsViewModel`** | StateFlow emissions during category selection and pull-to-refresh. | Coroutine `Turbine` test asserting UI state flows. | **Low** |

---

## 5. Link-Only Source Tests

[LinkOnlySourcesTest.kt](file:///d:/News/app/src/test/java/uk/sume/news/LinkOnlySourcesTest.kt) (offline, no network):
- Host matching for `LinkOnlySources.forUrl` / `isLinkOnlyArticle`.
- `RssParser` on a feed shaped like the publisher's: only title, link, date and short description survive; `content:encoded`, `media:content`, `enclosure` and embedded images are ignored; description is truncated at 500 characters; other feeds still read images.
- `LinkOnlyFetchPolicy`: the 30-minute floor, longer `max-age` / `ttl` / `Retry-After` honored, no 24-hour ceiling (48 h and 72 h instructions honored, one-year overflow bound), stored `ttl` still applied after a 304.
- `SourceConfig.parseEnabledIds`: missing/disabled means off; unreadable file is not validated.

```powershell
./gradlew testDebugUnitTest --tests "uk.sume.news.LinkOnlySourcesTest"
```

JVM tests use the real `org.json` (`testImplementation("org.json:json:20231013")`) because `android.jar` only provides non-functional stubs. Not covered by automated tests: the network fetch path, the purge on withdrawal, and the Detail screen behavior (these need manual verification on a device).

**Backup test (fixed 2026-12-11):** `BackupHelperTest.testSerializationDeserialization` used to fail at `is_ai_enabled`. Cause was the test's `MockSharedPreferences`: `apply()` was a no-op and each `edit()` reset the editor to the last saved snapshot, so a second preference write discarded the first. `BackupHelper` itself was correct. The mock editor now writes through on `apply()`/`commit()`.

**Live feed tests:** the three live `DefaultFeedsTest` tests depend on publisher sites. On 2026-12-14 the cause of most 403/406/302 responses turned out to be the browser User-Agent: the app and this test now retry as `StreamFolio/<version>` (`UserAgentFallbackInterceptor`, covered by `UserAgentFallbackInterceptorTest`). Daily Maverick refused both and was replaced by GroundUp (ZA). `mothership.sg/feed/` serves a sitemap, not RSS, and was removed from the SG list. Nine affected feeds, their first article page and images were checked on a device (Singapore network). Full run that day: 53 tests, 1 failure, a one-off empty response from Business Times that returned 54 items on three rechecks.
