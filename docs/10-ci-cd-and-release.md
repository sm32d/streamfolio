# 10 — CI/CD, Build & Release Engineering

> **Last verified commit:** `aaac96970daf81cd5d75cf5fa56dfebf2ecb6b48`  
> **Analysis Date:** 2026-08-25  
> **Release Artifact:** Android App Bundle (`.aab`) & Universal Signed APK (`.apk`)

---

## 1. Pipeline Status & External Infrastructure

> [!NOTE]
> **Status: PR validation in repo, releases manual.**  
> [`.github/workflows/android-ci.yml`](file:///d:/News/.github/workflows/android-ci.yml) (added 2026-12-11) runs `lintDebug` and `testDebugUnitTest -PskipLiveFeedTests` on pushes and pull requests to `master`, and uploads the reports. A weekly schedule (Mondays 06:00 UTC) and manual dispatch run the live `DefaultFeedsTest` instead. The workflow has **not yet run on GitHub**; `lintDebug` passes locally against `app/lint-baseline.xml`, but the workflow itself is unverified on GitHub (`Unknown / Requires Confirmation`). `gradlew` is stored without the executable bit, so the workflow runs `chmod +x gradlew`. The workflow token is limited to reading the repository (`permissions: contents: read`). Version updates, signing, release bundles and Google Play uploads are still executed locally via Gradle CLI and `update-version.ps1`.

---

## 2. Release Build & Packaging Workflow

```mermaid
graph TD
    Step1["1. Bump Version<br/>(update-version.ps1)"] --> Step2["2. Execute Unit Tests<br/>(./gradlew testDebugUnitTest)"]
    Step2 --> Step3["3. Build Release Bundle<br/>(./gradlew bundleRelease)"]
    Step3 --> Step4["4. R8 Code Minification & Resource Shrinking<br/>(proguard-rules.pro)"]
    Step4 --> Step5["5. Sign AAB with Release Keystore<br/>(jarsigner / Google Play App Signing)"]
    Step5 --> Step6["6. Upload to Google Play Console<br/>(Internal / Closed / Production Track)"]
```

### Step 1: Versioning Bump Utility
Execute the bundled PowerShell script to bump `versionCode` and `versionName`:

```powershell
# Working directory: d:/News
.\update-version.ps1
```

This updates:
- [app/build.gradle.kts](file:///d:/News/app/build.gradle.kts#L23-L24): `versionCode = <newCode>`, `versionName = "<newName>"`
- [SettingsMainScreen.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/screens/settings/SettingsMainScreen.kt#L230): UI version string

### Step 2: Build Release App Bundle (AAB)

```powershell
# Generate optimized Release App Bundle
./gradlew bundleRelease

# Output Artifact Location:
# app/build/outputs/bundle/release/app-release.aab
```

### Step 3: Build Release APK (For Direct Sideloading)

```powershell
# Generate Minified Release APK
./gradlew assembleRelease

# Output Artifact Location:
# app/build/outputs/apk/release/app-release-unsigned.apk
```

---

## 3. R8 Minification & Code Shrinking

Configured in [app/build.gradle.kts](file:///d:/News/app/build.gradle.kts#L29-L38):

```kotlin
buildTypes {
    release {
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(
            getDefaultProguardFile("proguard-android-optimize.txt"),
            "proguard-rules.pro"
        )
    }
}
```

- **Keep Rules ([proguard-rules.pro](file:///d:/News/app/proguard-rules.pro)):** keeps source file and line numbers for stack traces, and the no-argument constructors of ML Kit's `ComponentRegistrar` classes. Libraries add their own bundled rules on top.
- **AGP 9 and reflection:** keeping a class no longer keeps its constructor. Without the registrar rule, the minified build crashed on opening an article (`NullPointerException` in `LanguageIdentification.getClient()`) while debug builds and `assembleRelease` itself succeeded. Run the `rc` build on a device before a release.

### Release candidate (`rc`) build

The `rc` build type is the release build (minified, not debuggable) for testing on a device. It is signed with the debug key and uses the package `uk.sume.streamfolio.rc`, so it installs next to the debug and Play apps. Do not publish it.

```powershell
./gradlew installRc
```

```powershell
adb shell am start -n uk.sume.streamfolio.rc/uk.sume.streamfolio.MainActivity
```

To read a crash from it, pass the trace through the SDK's `retrace` tool with `app/build/outputs/mapping/rc/mapping.txt`.

---

## 4. Baseline Profile Generation

> **Correction:** this section previously claimed a baseline profile was already shipped under `app/release/baselineProfiles/`; that directory exists but was empty — no profile was actually being generated or installed. The infrastructure below is what actually exists as of this doc's last verification, and has been run end-to-end against a physical device.

A **[`:baselineprofile`](file:///d:/News/baselineprofile/build.gradle.kts)** module (`com.android.test`, using the `androidx.baselineprofile` Gradle plugin) generates a real one. `:app` depends on it via `baselineProfile(project(":baselineprofile"))` and installs `androidx.profileinstaller` at runtime so ART actually uses the checked-in profile to precompile hot paths ahead-of-time instead of interpreting/JIT-warming them on first run — this is what "esp on load" perf work targets.

```powershell
# Runs against whatever device `adb devices` sees — a physical phone (USB debugging on) or a
# manually started emulator. No Gradle Managed Device / virtualization needed.
./gradlew :app:generateReleaseBaselineProfile

# Writes the human-readable profile to:
# app/src/release/generated/baselineProfiles/baseline-prof.txt
# Commit that file (it's real source, not build output — nothing in .gitignore excludes it)
# so release builds ship it.
```

Last generated against a CPH2651 (Android 16 / API 36) physical device: ~26,000 profile rule lines covering the app's cold-start path.

[`BaselineProfileGenerator.kt`](file:///d:/News/baselineprofile/src/main/java/uk/sume/streamfolio/baselineprofile/BaselineProfileGenerator.kt) currently profiles **cold app start only**. Extending it to also cover opening an article (the other perf-sensitive path worked on this session) needs a stable UiAutomator selector for the first list card — e.g. a `Modifier.testTag(...)` on `ArticleListItem` in [HomeScreen.kt](file:///d:/News/app/src/main/java/uk/sume/streamfolio/ui/screens/HomeScreen.kt), since there's currently nothing else to reliably target it from outside Compose.

---

## 5. App Signing Process (Play Store & Direct APK)

**Automated route:** run `.\release.ps1` from the repo root. It takes the keystore path and alias from `-KeystorePath` / `-KeyAlias`, the environment, or a git-ignored `keystore.properties` (`keystorePath=C:/path/to/keystore`, optional `keyAlias=`), and asks for anything missing plus the passwords (hidden prompts; passwords reach Gradle only through process environment variables), builds the signed APK and AAB, verifies the APK signature, refuses to continue unless the certificate SHA-256 starts `C2:C5:6D` (the v1.5.1 APK key), and copies the results to `release-out\streamfolio_v<version>.apk` and `.aab` (git-ignored). `app/build.gradle.kts` defines the `release` signing config only when both the keystore path and the keystore password are set (so a path in `keystore.properties` alone does not break plain `assembleRelease`), with the passwords and alias read the same way (`STREAMFOLIO_KEYSTORE_PASSWORD`, `STREAMFOLIO_KEY_ALIAS`, `STREAMFOLIO_KEY_PASSWORD`). Without them, `assembleRelease` and `bundleRelease` still build, unsigned (verified 2026-12-18). Android Studio *Build > Generate Signed Bundle / APK* also works. The signed path of `release.ps1` has not been run yet, and which keystore holds the `C2:C5:6D` key is Unknown / Requires Confirmation until it has.

To sign an unsigned APK for testing or direct distribution:

```powershell
# 1. Align the APK
zipalign -v -p 4 app-release-unsigned.apk app-release-aligned.apk

# 2. Sign with release keystore using Android apksigner
apksigner sign --ks streamfolio-release.jks --ks-key-alias streamfolio --out app-release-signed.apk app-release-aligned.apk

# 3. Verify signing
apksigner verify app-release-signed.apk
```

---

## 6. GitHub Actions CI

The committed workflow is [`.github/workflows/android-ci.yml`](file:///d:/News/.github/workflows/android-ci.yml). Jobs:

| Job | Trigger | Steps |
| :--- | :--- | :--- |
| `build-and-test` | push / PR to `master`, manual | `chmod +x gradlew`, `./gradlew lintDebug`, `./gradlew testDebugUnitTest -PskipLiveFeedTests`, upload reports |
| `live-feed-check` | weekly (Mon 06:00 UTC), manual | `./gradlew testDebugUnitTest --tests "uk.sume.news.DefaultFeedsTest"` |

`-PskipLiveFeedTests` is handled in `app/build.gradle.kts` (`tasks.withType<Test>` filter) and excludes the three live-network tests. There is no release build or signing in CI (signing keys are not stored in the repo); instrumented tests (`MigrationTest`) are not run in CI because they need an emulator.
