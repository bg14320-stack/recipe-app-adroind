# RecipeBook — automatic-first recipe import (0.2.1)

Android only · Kotlin · Compose / Material 3 · MVVM · Room · Android 8.0+ (API 26). The connected repository/checkout is `recipe-app-adroind`.

## Why the previous app stopped at “source identified”

The previous primary button called only `ImportViewModel.validate()`. Sharing also stopped at validation; the automatic API call was a separate secondary action, and manual text was the main flow. Service settings were session-only, with no deployed/default backend URL or configured provider credentials. Building `main` before the Day 2 branch was merged could also produce the older validator-only APK. Check the run's branch and install version **0.2.1** from this upgrade's artifact, rather than an old main-branch artifact.

This branch retains Day 2 and changes the actual flow: **URL/share → validation → authenticated HTTPS service → permitted platform text → recipe parsing → required-field checks → preview**. Identifying a hostname is never presented as extraction success. The code cannot supply platform access or hosting that has not been configured.

## Use the app

1. Configure the publisher's real import service once under **Import → Import connection**, or use the public default URL supplied by the publisher. A service access token is still required. This is not an Instagram/YouTube/Pinterest key.
2. Paste a source URL and tap **Import recipe automatically**, or share one link to RecipeBook from another app. Shared links start the same automatic operation immediately. The URL is sent only to your configured service; editing the URL cancels the pending result.
3. Watch the validation/fetching state. If accessible source text includes a title, ingredients and instructions, RecipeBook opens the editable preview. Missing quantities, times or servings stay missing. Nothing is generated or estimated.
4. If the platform denies access, the service is missing, a short Pin URL is unsupported, the quota is exhausted, or the source is incomplete, the screen gives that reason and a remedy. Incomplete text is **not** reported as a completed extraction. You can review partial source details without saving an incomplete recipe.
5. Only after such an attempt, **Use pasted source text as fallback** reveals manual import. Paste text you may use, with `Ingredients:` / `Instructions:` headings or schema.org Recipe JSON. An unstructured transcript may require manual source-backed editing; it is not semantically guessed.
6. Review/edit and tap **Save recipe on this device**. My recipes supports title/ingredient search, detail view, editing, original links and confirmed deletion.

No recipe is silently saved or overwritten by an import attempt. Title, at least one ingredient and at least one instruction are required. Provenance distinguishes official API source text, owner-authorized YouTube captions, pasted fallback text and user edits. There is no AI-generated content, paid AI service, scraping, login/paywall bypass or video analysis.

## What automatic access can actually retrieve

| Platform | Supported official automatic path | Restrictions / explicit fallback |
| --- | --- | --- |
| Instagram posts/Reels | Caption and permitted image reference from an authorized professional account's accessible media | Not unrestricted public/private creators' content. Needs approved account/token/API configuration. Searches at most 300 accessible records; unmatched media shows an account-access explanation. |
| YouTube videos/Shorts | Accessible Data API title, channel and description; optional official captions.list/download with an authorized owner OAuth token | An API key cannot download arbitrary transcripts. Missing description/captions or insufficient recipe details remain failures/incomplete drafts, not inferred recipes. No video/audio analysis. |
| Pinterest | Description/title/attribution and permitted image reference from Pins the authorized app/account may read | Requires API v5 permissions. Full numeric `/pin/{id}/` URLs are supported. `pin.it` redirects are not scraped; the UI asks for a full URL or source-text fallback. |

**Live platform access and hosting are not configured or verified in this workspace.** The code implements these paths and tests their contracts, but the default build cannot fetch real recipes until a reachable, authorized HTTPS service is configured. No unrestricted three-platform integration is promised.

## Set up real automatic imports

See [server/README.md](server/README.md) for provider scopes/credentials, current official documentation, single-user hosting/security limits, costs, and HTTPS deployment. Required sequence:

1. Deploy the included service behind a trusted HTTPS hostname and configure its high-entropy service token using the host's secret manager. Its Python listener stays loopback-only. Do not expose its HTTP listener publicly.
2. Enable/configure only the official provider adapters you have access to: YouTube API key or authorized OAuth token; approved Instagram account/token/version; Pinterest OAuth `pins:read` access. Platform credentials stay on the server.
3. Verify real content access for each intended platform/account. `/health` only establishes process readiness, not API readiness. Check that an actual caption/description/transcript contains recipe details.
4. Optionally set the **non-secret** GitHub repository Actions variable `RECIPEBOOK_BACKEND_URL` to your HTTPS base URL. The workflow passes this public address into BuildConfig. Never put a service token or platform key into this variable, Gradle properties, source or the APK. Without a published default, enter the URL in Import connection.
5. On the phone, save the service token under Import connection, then retry/share a recipe link. The token is AES-GCM encrypted with an Android Keystore key, bound to that exact service URL, excluded from backup and not shown in the UI. An endpoint change requires its own token. Remove saved connection disconnects it. Corrupt/invalidated keys require reconnection instead of falling back to plaintext.

Local builds can supply only the public address through `RECIPEBOOK_BACKEND_URL` or `-PrecipebookBackendUrl=https://your-host.example`. Invalid/insecure/credential-bearing/query URLs fail Gradle configuration. No placeholder service is presented as a working deployment.

## Saved recipes and privacy

Room `recipebook.db` and exported **schema version 1 are unchanged** from Day 2. Saved recipes, literal Unicode title/ingredient search, updates and deletion are preserved; no destructive migration is used. Recipes survive normal process death/restarts and compatible signed upgrades. Backups and device transfer remain excluded; clearing storage or uninstalling deletes the catalogue.

The service connection persists encrypted on this device; unfinished drafts and pasted fallback text remain in memory. No raw caption is stored separately from saved recipe fields. Sharing or tapping automatic import sends the validated URL to the configured service. Pasted fallback text stays local. There is no URL/body/token logging, analytics, Firebase, account creation, ads or payments.

Internet is the only system network permission; no camera/storage permission is requested. Cleartext is disabled. Backend redirects are refused without forwarding the token. Images are optional permitted HTTPS references, loaded only after an explicit **Load permitted image** action; Coil may cache them. Offline saved text/search and manual fallback remain usable. The backend returns image references only after the operator explicitly enables image reuse rights.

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

The **Android build** workflow in `.github/workflows/android-build.yml` runs JVM unit tests, Android lint, and a debug APK build. It runs automatically on pushes to `main`, `codex/recipebook-day2-import` or `codex/recipebook-automatic-import`, and pull requests targeting `main`, and supports manual runs. The delivery-branch push trigger permits a build without requiring API-based PR creation. The runner uses Ubuntu 24.04, Temurin JDK 21, Android SDK Platform 35 / Build Tools 35.0.0, and this project's Gradle wrapper. Actions are pinned to exact commits; the workflow token has read-only repository access and no application secrets are required.

### Run the workflow

1. The workflow already exists on `main`. To build this upgrade before merging, use the `codex/recipebook-automatic-import` branch in the branch selector below. After reviewing and merging this upgrade, use `main`. Pull requests targeting `main` also run automatically.
2. Open the connected GitHub repository in a browser and select **Actions**.
3. Select **Android build** in the workflow list.
4. Click **Run workflow**, choose `codex/recipebook-automatic-import` (or `main` after merge), and click the green **Run workflow** button. A push to `main` also starts a run automatically.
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
4. Open **RecipeBook** and try Import Recipe with an Instagram, YouTube/Shorts, or Pinterest HTTPS link. You can also choose RecipeBook from another app's Share Sheet. Tap Import recipe automatically, or share a link to RecipeBook. Review source-backed fields before saving. A missing service/permission is shown as an explicit failure with manual fallback.

This is a debug build for testing, not a Play Store release. Each fresh GitHub runner may create a different debug signing key. If Android refuses an update because its signature differs, do not uninstall an app containing recipes you need. Update using the same signing key as the installed APK. This project cannot recover an old ephemeral GitHub runner key. Uninstalling removes the entire local catalogue; no export/sync feature is implemented.

## Acceptance and verification limits

On a phone, check both cold and warm sharing, a complete accessible recipe, denied Instagram access, a short Pinterest link, an incomplete caption, quota/network failure, cancellation while editing a URL, saving/searching/editing/deleting recipes, and restarting after saving the import connection. Check dark mode, large fonts, rotation and opt-in image failure. Use the same signing key for an in-place upgrade if the device contains saved recipes.

Automated tests include real Room disk persistence, preserved Day 1/Day 2 regressions, automatic state transitions, incomplete-source handling, Activity share-to-import wiring, and a real loopback HTTPS server with a trusted test CA (certificate/hostname verification remains enabled). Platform response fixtures are explicitly mocked; neither those tests nor APK compilation prove live platform access or physical-device rendering. The Android Keystore provider itself requires device validation; tests exercise authenticated AES-GCM/preferences persistence with a test key.

## Code map

- `ui/RecipeViewModel`: automatic URL-to-preview state machine, cancellation, typed failure reasons, fallback gating and persistence actions.
- `ui/RecipeBookApp`: automatic-first Import screen, status/remedies, review and preserved Room catalogue UI.
- `data/extraction`: strict link-to-adapter routing, bounded HTTPS transport, known service error codes, conservative recipe parsing and source provenance.
- `data/settings`: service URL and AES-GCM token persistence using Android Keystore; no platform API credentials.
- `data/storage` and `app/schemas`: unchanged Room v1 catalogue and validation.
- `server`: fixed-host official APIs, optional owner-authorized captions, no scraping/redirects, bounded responses and redacted errors.

OCR, public sharing, cloud sync, AI suggestions and direct video analysis are not implemented.

## Local verification result

Version 0.2.1 passes **72 Android/JVM tests**, **20 backend tests**, lint with no issues, debug APK compilation, APK signature verification, actionlint, and positive/negative public-backend URL build checks. No tests failed or were skipped. The tests cover automatic URL-to-preview/save transitions for all three platform routes, real trusted-CA HTTPS requests, typed access/quota errors, malformed/oversized data, no token forwarding on redirects, incomplete-source classification, cancellation of stale results/errors, encrypted persistent connection settings, Activity share wiring, and the existing real Room catalogue tests.

This is local verification, not proof of live platform access, a deployed backend, physical-device rendering or a successful GitHub Actions artifact upload. For the new app, select the `codex/recipebook-automatic-import` run and verify version 0.2.1; do not mistake an older main/Day 2 artifact for this upgrade.
