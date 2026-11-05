# RecipeBook — Day 2

Android only · Kotlin · Jetpack Compose · Material 3 · MVVM · Room · Android 8.0+ (API 26). The connected checkout/repository is currently spelled `recipe-app-adroind`; the app is RecipeBook. Day 1 link validation and Android Share Sheet handling are retained.

## What works without accounts or API keys

1. Open **Import**, paste a supported social link, and tap **Check source link**. Alternatively share a link/caption with one URL to RecipeBook using Android's Share Sheet.
2. Paste caption, transcript, recipe text, or schema.org Recipe JSON that you are allowed to use. For plain text, use **Ingredients:** and **Instructions:** (or **Method:** / **Directions:**) headings. A transcript without identifiable sections will need manual editing; the parser does not guess ingredients from narration.
3. Tap **Extract from pasted text**. Review the title, ingredients/quantities, numbered instructions, preparation/cooking times, servings, attribution and optional permitted image reference.
4. Edit the preview and add missing details from the source. Title, at least one ingredient, and at least one instruction are required. Unknown amounts, times and servings stay blank; nothing is invented. Provenance shows pasted text versus official API text and whether you edited it. No AI suggestions or AI services are included.
5. Tap **Save recipe on this device**. Open **My recipes** to search by title/ingredient, view a recipe, edit it, open the original link, or delete it after confirmation. Room persists saved recipes across process death/restarts. Unsaved drafts and service credentials are session-only; save a draft before leaving the screen.

For example, paste your own text in this format (the app does not seed example recipes):

```text
Title: My omelette
Preparation time: 5 minutes
Cooking time: 3 minutes
Servings: 1
Ingredients:
2 eggs
salt to taste
Instructions:
Beat the eggs.
Cook in a pan until set.
```

Quantities remain source text (including fractions, units and “to taste”), rather than being converted or estimated. Structured JSON supports Recipe objects in arrays or `@graph`, recipeIngredient, nested HowToSection/HowToStep instructions, author, image, times and recipeYield. Malformed JSON, oversized input and incomplete recipes produce messages rather than fake success. Missing attribution can be entered manually; the source URL is always retained.

## Platform support — actual limits

| Platform | Working default | Optional automatic path / limitations |
| --- | --- | --- |
| Instagram Reels/posts | Paste permitted caption/recipe text, preview, save locally | Server-side official Instagram API adapter for an authorized professional account's accessible media; not arbitrary/private creators' posts. Requires approved Meta configuration. |
| YouTube videos/Shorts | Paste permitted description/transcript/recipe text, preview, save locally | Server-side Data API adapter reads accessible title/channel/description. It does not retrieve arbitrary transcripts or analyze videos. Requires a YouTube API key and quota. |
| Pinterest pins | Paste permitted recipe text, preview, save locally | Server-side API v5 adapter for Pins the authorized account/app may read. Requires OAuth access and pins:read permissions. Short `pin.it` links remain manual; use a full numeric Pin URL for the API path. |

The optional adapters are implemented and tested with mocked official responses, **not verified live**. No backend is deployed and no platform credentials are configured here. With no service, **Try official API import** tells you to use pasted text; it never simulates a recipe. Incomplete provider text opens a reviewable draft and cannot be saved until required fields are supplied. No social webpage scraping, authentication bypass, paywall bypass, unofficial transcript tool, or direct video analysis is included.

### Optional automatic import service

See [server/README.md](server/README.md) for exact credentials, official documentation links, API permissions, hosting, costs, single-user authentication and deployment limits. The included Python service uses only official API hosts and keeps platform credentials server-side. No paid AI is used. Hosting/bandwidth, app approvals and provider quotas remain your responsibility.

Deploy behind authenticated HTTPS first. In **Import → Optional automatic import settings**, enter your trusted HTTPS base URL and a service access token (not a platform key). These values stay in memory only. Automatic import sends the validated source URL to that service only when tapped; pasted text stays local. Tokens are not embedded in the APK. This is an optional private single-user adapter, not a provisioned public multi-user backend.

## Privacy, images, and storage

Room database `recipebook.db` is app-private. Source URLs and attribution are saved with each recipe; no raw pasted caption/transcript is saved separately. Search uses literal substrings, so `%` and `_` are not SQL wildcards. Database version 1 is exported under `app/schemas`; there are no destructive migrations. Android backup and device transfer are excluded. Uninstalling or clearing app storage deletes the catalogue; no cloud sync or export is implemented yet.

There are no accounts, analytics, URL/body/token logging, ads, Firebase, payments, or client-side platform credentials. Internet is the only added system permission; no camera/storage permission is requested. AndroidX also contributes its signature-only internal receiver permission. Cleartext network traffic is disabled. Offline manual import, stored text and local search work without a service.

Images are optional HTTPS references, not automatically copied or downloaded from posts. Add only images you may use. On a saved recipe, **Load permitted image** explicitly contacts the image host; Coil may cache that image on the device. Server-supplied image references are off by default until the operator confirms rights. Unavailable images show an error without losing the recipe. Images and original links can contact third parties only after those explicit actions.

## Source-link policy

Exact hosts: `instagram.com`, `www.instagram.com`, `youtube.com`, `www.youtube.com`, `m.youtube.com`, `youtu.be`, `pinterest.com`, `www.pinterest.com`, `pin.it`. HTTPS and a non-root path are required; YouTube `/watch` needs `v`. Embedded credentials, custom/empty ports, deceptive subdomains/Unicode lookalikes, malformed URLs, control characters, and multiple-link shares are rejected. Input is capped at 4,096 characters. Surrounding whitespace is trimmed; tracking queries/fragments are stripped while YouTube's video ID is retained. The Share Sheet can extract one URL from a caption; manual URL input expects the URL alone. Initial-host validation does not establish the destination of a shortener; this app/backend never follows social short-link redirects automatically.

## Build and test locally

Use JDK 17 or 21, Android SDK Platform 35 and Build Tools 35.0.0. Open this folder in Android Studio or configure `ANDROID_HOME`/ignored `local.properties`, then:

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
python3 -m unittest discover -s server/tests -v
```

Gradle 8.11.1 (distribution checksum pinned), AGP 8.9.2, Kotlin/Compose compiler 2.1.20, KSP 2.1.20-1.0.32, Room 2.7.1, Compose BOM 2025.04.01, lifecycle 2.8.7, serialization 1.8.0 and Coil 2.7.0 are pinned. JVM target is 17. Room schemas are committed; generated build outputs and APKs are ignored. The local database tests use Robolectric with a real Room/SQLite database, including close/reopen persistence; no emulator is needed. The first test run downloads Robolectric's verified Android runtime from Maven Central.

APK: `app/build/outputs/apk/debug/app-debug.apk`. JVM reports: `app/build/reports/tests/testDebugUnitTest/`. Lint report: `app/build/reports/lint-results-debug.html`.

In this prepared cloud workspace use:

```sh
export JAVA_HOME=/workspace/android-tools/jdk-21.0.13+9
export ANDROID_HOME=/workspace/android-tools/sdk
export GRADLE_USER_HOME=/workspace/android-tools/gradle-home
# Propagate the cloud proxy/trusted CA to Robolectric's forked JVM too:
export JAVA_TOOL_OPTIONS='-Dhttp.proxyHost=proxy -Dhttp.proxyPort=8080 -Dhttps.proxyHost=proxy -Dhttps.proxyPort=8080 -Djavax.net.ssl.trustStore=/etc/ssl/certs/java/cacerts'
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Those proxy settings are specific to this managed environment and are unnecessary on GitHub-hosted runners/normal local Android Studio installs. Do not disable TLS or checksum verification.

## Build and download the APK on GitHub (no Android Studio needed)

The **Android build** workflow in `.github/workflows/android-build.yml` runs JVM unit tests, Android lint, and a debug APK build. It runs automatically on pushes to `main` or `codex/recipebook-day2-import`, and pull requests targeting `main`, and supports manual runs. The Day 2 branch push trigger permits a build without requiring API-based PR creation. The runner uses Ubuntu 24.04, Temurin JDK 21, Android SDK Platform 35 / Build Tools 35.0.0, and this project's Gradle wrapper. Actions are pinned to exact commits; the workflow token has read-only repository access and no application secrets are required.

### Run the workflow

1. The workflow already exists on `main`. To build Day 2 before merging, use the `codex/recipebook-day2-import` branch in the branch selector below. After reviewing and merging Day 2, use `main`. Pull requests targeting `main` also run automatically.
2. Open the connected GitHub repository in a browser and select **Actions**.
3. Select **Android build** in the workflow list.
4. Click **Run workflow**, choose `codex/recipebook-day2-import` (or `main` after merge), and click the green **Run workflow** button. A push to `main` also starts a run automatically.
5. Open the new run and wait for the **Build, test, and package** job to finish successfully (green). If a step is red, open it to read its error. Tests, lint errors, build failures, and a missing/empty APK fail the job; APK upload only happens after the checks succeed.

### Download the APK

1. Sign in to GitHub with access to the repository and open **Actions → Android build**.
2. Select a successful run for the branch/commit you want. Check that **Upload debug APK** succeeded; a local cloud build alone does not create a GitHub artifact.
3. Scroll to **Artifacts** at the bottom of that run's summary.
4. Click **RecipeBook-Debug-APK** to download its ZIP file.
5. Extract the ZIP. Inside is **app-debug.apk**.

Artifacts are requested for **30 days** of retention. Expired or deleted artifacts must be rebuilt with another workflow run. This setup does not itself prove that a GitHub-hosted run has succeeded; the APK is downloadable from Actions only after a run successfully uploads it. If artifacts are missing, check the upload step rather than assuming the build finished.

### Install on your Android phone

1. Use an Android 8.0 (API 26) or newer phone. Download and extract the artifact on the phone, or transfer `app-debug.apk` from your computer using USB or a file-sharing method you trust.
2. Open `app-debug.apk` using the phone's Files app.
3. If Android prompts you, allow **Install unknown apps** for the browser or Files app you used (the exact wording varies by phone), then return and tap **Install**. You can turn this permission off afterward.
4. Open **RecipeBook** and try Import Recipe with an Instagram, YouTube/Shorts, or Pinterest HTTPS link. You can also choose RecipeBook from another app's Share Sheet. Use the manual-text import and review the recipe before saving. Automatic import requires the optional service described below.

This is a debug build for testing, not a Play Store release. Each fresh GitHub runner may create a different debug signing key. If Android refuses to update an older RecipeBook install because its signature differs, uninstall the old debug app first, then install the new APK. Uninstalling removes any app data; do not do this if you need to preserve it.

## Phone acceptance checks

No device/emulator runtime result is implied by unit tests or APK compilation. Install a newly built APK and check:

- Share a supported link while RecipeBook is closed, then repeat while it is open. Confirm platform identification and readable invalid/missing-input errors.
- Paste your own complete recipe text. Check exact quantities, edit the preview, save, force-stop/reopen, and verify the same saved details are present.
- Paste incomplete text. Confirm missing ingredients/instructions are not guessed and saving is blocked until you add source-backed details.
- Search a title and an ingredient, including a literal `%`. Open the original source. Edit a saved recipe and confirm it updates rather than duplicates.
- Delete one recipe: cancel once, confirm once, and verify others remain.
- Leave the service unconfigured and tap automatic import: expect a manual-text fallback message, never a fake extraction.
- Test an approved configured service separately for each platform. Treat missing permissions, unavailable content and quota failures as manual fallbacks, not successful extraction.
- Check dark mode, large fonts, rotation, keyboard scrolling, opt-in image failure, and offline saved-recipe access. Unsaved drafts/service tokens do not survive process death; Room recipes do.

## Code map

- `data/RecipeLink*`, `SharedLinkParser`: retained Day 1 strict link/share handling.
- `data/extraction`: deterministic recipe parser, draft validation, platform adapters and bounded HTTPS client.
- `data/storage`: Room entity, DAO, JSON list converters, database and repository.
- `ui/ImportViewModel`: Day 1 validation state; `ui/RecipeViewModel`: import, preview, catalogue and persistence state.
- `ui/RecipeBookApp`: Home/search, Import, preview/edit and detail/delete screens.
- `server`: optional authenticated official-provider gateway, configuration example and Python tests.
- `app/src/test`: Day 1 regressions plus parser, draft, adapter, ViewModel and real local Room tests.

AI recipe generation, OCR, public sharing, cloud sync, ingredient matching, ads and direct video analysis are not part of this implementation.

## Verified Day 2 result

Local verification completed with **50 passing Android/JVM tests** (including all 17 Day 1 regressions, real Room disk reopen/search/update/delete, parser-to-Room flows for all three platforms, and Robolectric cold/warm share-intent checks), **14 passing backend tests**, no failed or skipped tests, lint with no issues, a successful debug APK build, and APK signature verification. Workflow syntax passes actionlint. Provider tests explicitly mock official API responses; they do not demonstrate live platform access. Robolectric Activity tests do not replace physical-device visual/Share Sheet acceptance tests.

No live platform credentials, hosted backend, physical-device UI session, or successful GitHub-hosted upload has been verified here. The workflow uploads `RecipeBook-Debug-APK` after successful checks; treat the artifact as available only when that run's upload step succeeds. The local APK is available at the build path above, outside Git.
