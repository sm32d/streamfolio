# 06 — Authentication, Authorization & Security Architecture

> **Last verified commit:** `aaac96970daf81cd5d75cf5fa56dfebf2ecb6b48`  
> **Analysis Date:** 2026-08-25  
> **Security Posture:** Zero-Auth / 100% On-Device / Threat Model with Layered Defensive Controls

---

## 1. Identity & Access Control Model

StreamFolio does not implement remote authentication, OAuth2, session cookies, or user accounts. All state (reading history, custom feeds, bookmarks, and preferences) is stored in the application's private sandbox directory (`/data/data/uk.sume.streamfolio/databases/`).

### Access Control Matrix

| Component / Resource | Access Boundary | Authorization Mechanism | Code Reference |
| :--- | :--- | :--- | :--- |
| **Room SQLite DB** | App Private Storage | Linux User ID sandboxing (`Context.MODE_PRIVATE`) | [AppDatabase.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/data/local/AppDatabase.kt) |
| **SharedPreferences** | App Private Storage | `Context.MODE_PRIVATE` | [PreferencesHelper.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/data/local/PreferencesHelper.kt) |
| **`MainActivity`** | Public (Launcher) | `android.intent.action.MAIN` (Sanitizes extra URLs) | [MainActivity.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/MainActivity.kt#L29-L32) |
| **`WidgetConfigureActivity`** | System Launcher | `android.appwidget.action.APPWIDGET_CONFIGURE` | [AndroidManifest.xml](file:///d:/News/app/src/main/AndroidManifest.xml#L33-L39) |
| **`StreamFolioWidgetProvider`** | System AppWidget Manager | `exported="false"` | [AndroidManifest.xml](file:///d:/News/app/src/main/AndroidManifest.xml#L41-L50) |
| **`StreamFolioWidgetService`** | RemoteViews Framework | `exported="false"`, `permission="BIND_REMOTEVIEWS"` | [AndroidManifest.xml](file:///d:/News/app/src/main/AndroidManifest.xml#L52-L56) |
| **`TtsPlaybackService`** | Internal Explicit Intents | `exported="false"`, `foregroundServiceType="mediaPlayback"` | [AndroidManifest.xml](file:///d:/News/app/src/main/AndroidManifest.xml#L58-L62) |
| **`FileProvider`** | Internal Cache Sharing | `exported="false"`, `grantUriPermissions="true"` | [AndroidManifest.xml](file:///d:/News/app/src/main/AndroidManifest.xml#L64-L71) |

---

## 2. Threat Modeling & Defensive Controls

```mermaid
graph TD
    subgraph "External Attack Surfaces"
        MaliciousFeed["Malicious Custom RSS Feed / OPML"]
        MaliciousRedirect["HTTP/DNS Rebinding Redirect"]
        CorruptBackup["Malicious JSON Backup File"]
        UnsafeIntent["External Intent Injection ('article_url')"]
    end

    subgraph "StreamFolio Defensive Layer"
        SSRF_Check["UrlSecurityValidator &<br/>SsrfProtectionInterceptor"]
        XML_Sanitizer["XmlPullParser (FEATURE_PROCESS_DOCDECL=false)<br/>+ Jsoup HTML Safelist.none()"]
        Backup_Validator["BackupHelper Schema Validation<br/>+ String Bounds Clamping"]
        Intent_Sanitizer["UrlSecurityValidator.normalizeToHttps()"]
    end

    subgraph "Protected Core Assets"
        LocalNetwork["Internal LAN / Cloud Metadata Services"]
        AppDB[("Room Database & App Preferences")]
        UI_Render["Compose UI Rendering Context"]
    end

    MaliciousFeed --> SSRF_Check & XML_Sanitizer
    MaliciousRedirect --> SSRF_Check
    CorruptBackup --> Backup_Validator
    UnsafeIntent --> Intent_Sanitizer

    SSRF_Check -.->|"Blocks Probing"| LocalNetwork
    XML_Sanitizer -.->|"Strips Scripts & XXE"| UI_Render
    Backup_Validator -.->|"Prevents Crash / Pollution"| AppDB
    Intent_Sanitizer -.->|"Enforces HTTPS"| UI_Render
```

---

## 3. Implemented Security Controls

### 1. SSRF & DNS-Rebinding Prevention
- **Issue:** Users can input arbitrary RSS feed URLs or import OPML files containing internal IP addresses (e.g. `http://169.254.169.254/` cloud metadata or `http://192.168.1.1/` router endpoints).
- **Defense:**
  - [UrlSecurityValidator.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/util/UrlSecurityValidator.kt#L100-L123) rejects reserved IPv4 blocks (`127.0.0.0/8`, `10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`, `169.254.0.0/16`, `100.64.0.0/10`, `192.0.0.0/24`, `192.0.2.0/24`, `198.18.0.0/15`, `198.51.100.0/24`, `203.0.113.0/24`, `240.0.0.0/4`).
  - Blocks well-known cloud metadata hostnames (`metadata.google.internal`, `metadata.azure.internal`, `metadata.aws.internal`, `instance-data`).
  - `UrlSecurityValidator` also rejects IPv6 literals that are loopback, unspecified, link-local, unique-local (`fc00::/7`), multicast or IPv4-mapped private addresses, and numeric shorthand hosts such as `2130706433`, `0x7f000001` or `127.1`.
  - [SsrfProtectionInterceptor.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/data/network/SsrfProtectionInterceptor.kt) is installed with `addNetworkInterceptor` (not `addInterceptor`), so it runs for **every hop including redirects**. It checks the address OkHttp actually connected to (`chain.connection().route().socketAddress`), so there is no second DNS lookup to rebind. Before 2026-12-11 it was an application interceptor, which only saw the first URL: a public feed answering with a redirect to an internal address was not checked.
  - `SsrfSafeDns` (same file) wraps `Dns.SYSTEM` and refuses hostnames where any resolved address is private or reserved, so no socket is opened to them. OkHttp skips DNS for IP-literal hosts; the interceptor covers those (a connection to a literal internal IP is opened and then refused before any request is sent).
  - Both are applied to the `NewsRepository` client and to the Coil image loader in `StreamFolioApplication`. The Settings-screen image loader (fixed asset URL) is not covered.
  - Tests: `UrlSecurityValidatorTest`, `SsrfProtectionInterceptorTest` (includes a redirect to a blocked address; the interceptor's address check is a constructor parameter for this reason only).

### 2. XML External Entity (XXE) & Billion Laughs Mitigation
- **Issue:** Malicious RSS feeds containing `<!DOCTYPE>` declarations with external entities or nested entity expansions.
- **Defense:** [RssParser.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/data/network/RssParser.kt#L25) explicitly disables entity and document declaration processing:
  ```kotlin
  factory.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
  ```

### 3. HTML Injection & XSS Stripping
- **Issue:** RSS `<title>`, `<description>`, or `<content:encoded>` payloads containing malicious `<script>` tags, event handlers (`onerror`), or CSS overlay payloads.
- **Defense:** [RssParser.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/data/network/RssParser.kt#L14-L17) sanitizes all incoming titles and descriptions using Jsoup:
  ```kotlin
  private fun sanitizeHtml(input: String?): String {
      if (input.isNullOrBlank()) return ""
      return Jsoup.clean(input, Safelist.none()).trim()
  }
  ```

### 4. Backup Deserialization Hardening
- **Defense:** [BackupHelper.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/util/BackupHelper.kt) validates all parsed JSON fields:
  - Custom feed URLs are strictly required to be valid HTTPS (`sanitizeUrl(rawUrl, requireHttps = true)`).
  - String fields are bounded with `.take(N)` (`title.take(500)`, `fullText.take(50_000)`, `aiSummary.take(10_000)`).
  - Numeric ranges (e.g. `cacheHistoryDays in 1..36500`, `readerFontSize in 12f..30f`) are validated before applying to `PreferencesHelper`.

- **Link-only exclusion:** articles from link-only sources are neither exported nor restored, so a backup cannot bring back data after a publisher withdraws a source.

### 4a. Remote Source List Trust
- The remote source list is public static JSON fetched over HTTPS from the project repository. Anyone who can push to that branch can enable or withdraw link-only sources on installed apps. It carries no secrets and can only toggle sources the app already knows (`LinkOnlySources.all`); unknown ids are ignored. It is parsed defensively (`SourceConfig.parseEnabledIds`): invalid content is not validated, so link-only fetching stays suspended.
- Link-only feed requests identify themselves honestly (`StreamFolio/<version> ...` User-Agent) instead of the browser User-Agent used for other feeds.
- Other requests (feeds, article pages, images) are sent with a mobile-browser User-Agent. If a publisher refuses it (HTTP 302 without a redirect target, 403, 404 or 406), [UserAgentFallbackInterceptor.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/data/network/UserAgentFallbackInterceptor.kt) retries once as `StreamFolio/<version> (Android feed reader)`, so that publisher learns the request comes from StreamFolio. No user or device identifier is added.

### 4b. Size Limits
- [ResponseSizeLimitInterceptor.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/data/network/ResponseSizeLimitInterceptor.kt) fails a feed, article page or source list larger than 10 MB, and an image larger than 20 MB. It counts decompressed bytes, so a gzip bomb is stopped too.
- [SizeLimitedInputStream.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/util/SizeLimitedInputStream.kt) limits imported backups to 50 MB and OPML files to 5 MB.

### 4c. Articles Opened From Outside the App
- A share link (`https://streamfolio.sume.uk/open?url=...`) or another app's `article_url` extra can open any HTTPS page. If the article is not already cached it is held in memory only, is labelled with its real domain (never the page's `og:site_name`), and is stored only if the reader saves it, under the `SHARED` category that no feed screen lists. The title, text and image still come from the page.
- The Web View shows the domain of the page on screen above it, with "Not secure" for HTTP.

### 5. Sensitive Data & Logcat Redaction
- Log statements in [NewsRepository.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/data/network/NewsRepository.kt#L64-L66) use `safeHost(url)`, redacting query parameters, auth tokens, and URL paths, logging only the scheme and hostname.

---

## 4. Security Audit Findings & Prioritized Remediation

| Severity | Vulnerability / Finding | Location | Status / Mitigation Recommendation |
| :--- | :--- | :--- | :--- |
| **Fixed (2026-12-14)** | **Cleartext was permitted for publisher domains** | [network_security_config.xml](file:///d:/News/app/src/main/res/xml/network_security_config.xml) | Cleartext is now blocked everywhere; HTTP redirects are upgraded to HTTPS. |
| **Low** | **Custom Backup File Plaintext Storage** | [BackupHelper.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/util/BackupHelper.kt) | Backup files are exported as plaintext JSON to user-selected locations. Recommend offering Android Keystore / AES-GCM password-based encryption for exported backups. |
| **Info** | **Exported `MainActivity` & `WidgetConfigureActivity`** | [AndroidManifest.xml](file:///d:/News/app/src/main/AndroidManifest.xml) | `MainActivity` sanitizes incoming URLs via `UrlSecurityValidator.normalizeToHttps()`; see 4c for how such articles are handled. `WidgetConfigureActivity` cancels on invalid widget IDs. |
| **Info** | **No Commits of API Keys or Secrets** | Entire Repository | *Verified*: Zero hardcoded secrets found. |
