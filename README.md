# RecipeBook — Day 1

An Android recipe app foundation built with Kotlin, Jetpack Compose, Material 3, and MVVM. Android 8.0 (API 26) or newer is required. The existing checkout is named `recipe-app-adroind`; the app and Gradle project are named RecipeBook.

## What works today

- Home and Import Recipe screens, responsive up to a centered tablet layout, light/dark themes, scrollable content, and keyboard handling.
- Paste a URL, or choose RecipeBook in another app's Android Share Sheet (`ACTION_SEND`, `text/plain`). Both cold launch and a new share to an existing activity are handled.
- Local validation with loading, readable errors, platform identification, and a validated-link result. Editing the link clears old feedback and cancels stale validation.
- Links are checked locally. **Import does not extract or save a recipe yet.** No post, screenshot, video, or other content is downloaded.

## Run in Android Studio

1. Open this folder in a current stable Android Studio supporting Android Gradle Plugin 8.9.
2. Use JDK 17 or 21 for Gradle. Install Android SDK Platform 35 and Build Tools 35.0.0 using SDK Manager. Android Studio normally installs missing SDK packages during sync.
3. Let Gradle sync, select the `app` run configuration, and choose an emulator or Android phone (API 26+).
4. Press Run. Open **Import recipe**, paste `https://www.youtube.com/shorts/example`, and press **Import recipe**. This example passes format checks; no claim is made that it exists.

From a terminal with a JDK and `ANDROID_HOME` configured (or ignored `local.properties` containing `sdk.dir=/absolute/path/to/sdk`):

```sh
./gradlew testDebugUnitTest assembleDebug lintDebug
```

The first build needs Internet access to Google's Android Maven repository, Maven Central, and Gradle distribution servers. The wrapper pins Gradle 8.11.1 and checks its SHA-256. AGP 8.9.2, Kotlin/Compose compiler 2.1.20, Compose BOM 2025.04.01, and lifecycle 2.8.7 are pinned stable releases. JVM target is 17.

The APK is `app/build/outputs/apk/debug/app-debug.apk`. Unit-test reports are under `app/build/reports/tests/testDebugUnitTest/`. Lint results are under `app/build/reports/lint-results-debug.html`. The debug APK is for testing, not a signed store release.

## Quick phone/emulator checks

After installing with Android Studio or `adb install -r app/build/outputs/apk/debug/app-debug.apk`:

```sh
adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'https://youtu.be/example' -n com.recipebook/.MainActivity
```

- Expect Import Recipe and “YouTube link ready”. Repeat while the app is open to check warm sharing.
- Share missing text or paste `https://youtube.com.evil.example/watch?v=123`: expect an error.
- Edit after a result: feedback clears. Home and Android Back return to Home.
- Rotate, enlarge system font, open the keyboard, and try dark mode. Input survives rotation through the ViewModel; navigation uses saved Compose state.
- Force-stop and reopen: entered links/results are intentionally not persisted.

## Link policy and privacy

The exact supported hosts are `instagram.com`, `www.instagram.com`, `youtube.com`, `www.youtube.com`, `m.youtube.com`, `youtu.be`, `pinterest.com`, `www.pinterest.com`, and `pin.it`. Regional Pinterest domains and arbitrary subdomains are intentionally unsupported until explicitly reviewed.

Only HTTPS, a non-root path, and a single URL up to 4,096 characters are accepted. YouTube `/watch` links also need a nonempty `v` parameter. Invalid URIs, embedded credentials, explicit/empty ports, Unicode hostname lookalikes, host suffix tricks, backslashes, control characters, whitespace inside a link, and multiple-link payloads are rejected. The Share Sheet accepts a caption with exactly one URL; manual paste requires the URL alone. Surrounding whitespace is trimmed. Tracking queries and fragments are removed from the validated result; YouTube's `v` parameter is retained. The input itself stays visible for editing.

Validation checks format and the initial trusted host only. It does not verify that a post exists, is a recipe, is accessible, or that a short link's eventual redirect stays on the same platform. No redirects are followed. Any future backend fetcher must separately enforce destination/redirect and content access policies.

No Internet, camera, or storage permissions are requested. No secrets, analytics, URL logging, accounts, Firebase, ads, payments, or AI services are included. Links remain in memory for the session; there is no database and Android backup is disabled, with explicit cloud-backup and device-transfer exclusions for Android 12+. AndroidX adds a signature-only internal receiver permission; no sensitive system permission is requested. Do not paste private credentials into links.

## Code map

- `data/RecipeLinkValidator.kt`: pure Kotlin URL policy, separate from Android and UI.
- `data/RecipeLink.kt`: platform/link models and typed validation results.
- `ui/ImportViewModel.kt`: immutable StateFlow UI state, validation orchestration, cancellation.
- `ui/RecipeBookApp.kt`: Home/Import composables and navigation.
- `MainActivity.kt`: Android share-intent boundary, ViewModel ownership, and theme wiring.
- `ui/theme/Theme.kt`: Material 3 light/dark color schemes.
- `app/src/test`: local JVM tests for URL policy and ViewModel transitions; no network needed at test runtime.

The UI reads state and sends actions; it does not parse URLs or perform data access. Static Home content needs no separate ViewModel. A repository/data-source layer should be introduced when real storage or extraction is added, rather than inventing an unused network abstraction today.

## Later milestones (not implemented)

Social content extraction, screenshot OCR, AI-assisted recipe parsing, persistent personal catalogues, public sharing, ingredient matching, and AdMob banners require separate designs and privacy checks. Direct video analysis and paid features are excluded. No client API secret should be introduced when extraction is added.

## Cloud workspace

The prepared cloud environment retains JDK 21, Android SDK 35, and the Gradle cache outside the repository. In this workspace:

```sh
export JAVA_HOME=/workspace/android-tools/jdk-21.0.13+9
export ANDROID_HOME=/workspace/android-tools/sdk
export GRADLE_USER_HOME=/workspace/android-tools/gradle-home
./gradlew testDebugUnitTest assembleDebug lintDebug
```

The cloud Gradle user configuration supplies the environment's HTTP proxy and trusted Java certificate store. These machine-specific settings and `local.properties` are not committed. Normal Android Studio builds do not need those cloud paths or proxy settings.

## Verified Day 1 result

The complete command `./gradlew testDebugUnitTest assembleDebug lintDebug` succeeded in the prepared cloud workspace: 17 tests passed, none failed or skipped, the debug APK was generated, and lint reported no issues. The APK signature was also checked. No device/emulator was connected, so the phone/emulator checklist above remains a manual acceptance step; screen rendering and actual Android Share Sheet delivery were not exercised here.
