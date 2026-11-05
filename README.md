# RecipeBook Day 2 — Render free prototype (0.2.2)

**Deployment status: NOT DEPLOYED. No real backend URL is configured here. Live automatic recipe import has NOT been verified. Day 3 has not started.**

The backend code exists; the APK error “Automatic import has no configured service connection” was caused by an empty published URL and no deployed service, not by a successful extraction attempt. This branch supplies a deployable Render backend, approved recipe-website import and a fail-closed live verification gate. It does not create hosting or invent a working endpoint.

**Start here: [step-by-step Render account, free deployment, HTTPS verification and APK setup](docs/RENDER_DEPLOYMENT.md).** No paid hosting is enabled or authorized. The root [render.yaml](render.yaml) requests one **Free** native Python web service with auto-deploy off. If Render does not offer that free configuration, stop rather than choose paid hosting.

## What is implemented

Kotlin, Compose/Material 3, MVVM, Room, minimum API 26 / Android 8.0, SDK 35. Existing strict social URL validation, cold/warm sharing, source-backed preview/editing, local save/search/detail/update/delete and original-source attribution are retained. The Room v1 schema is unchanged; no destructive migration is used.

The main import action and share handler automatically validate the URL, call the configured authenticated HTTPS service, parse actual source text/Recipe metadata, and preview only a complete identifiable recipe. Missing required fields or denied access produce a specific explanation and manual-text fallback, never invented ingredients, amounts or instructions. Unknown optional quantities, times and servings stay blank. Manual paste is fallback, not the main flow.

| Source | Real implemented path | Requirements / restrictions |
| --- | --- | --- |
| Approved recipe websites | Direct public HTTPS HTML with schema.org Recipe JSON-LD; names, ingredient lines with quantities/units, servings, times, instructions, attribution | Exact publisher allowlist, permitted terms/use, public-only DNS pinned through TLS, allowed robots rules. No login/paywall/anti-bot bypass, redirect following, arbitrary text inference or inherited-proxy bypass. |
| YouTube/Shorts | Official title/channel/description and optional owner-authorized captions | Server-side YouTube Data API access; an API key does not grant arbitrary transcript downloads. Video-only recipes may be unavailable. |
| Instagram posts/Reels | Official caption/permitted image reference from accessible authorized professional-account media | Approved account/token/scopes/version. Not arbitrary private/consumer/other creators' content. At most 300 accessible records searched. |
| Pinterest | Official metadata/description for an authorized numeric Pin URL | Approved OAuth `pins:read` access. Short `pin.it` links stay unsupported for automatic resolution. |

**These are implemented code paths, not verified live integrations.** Hosting alone does not grant platform permission. Start with an approved complete recipe-website URL to verify the network flow without social API costs, then verify each authorized social source separately. There is no AI generation, paid AI, video analysis, scraping of protected pages, OCR, ads, Firebase, public sharing or Day 3 work.

## Deployment and connection

1. The owner must create/sign in to Render, authorize GitHub access for the existing repository, choose branch `codex/recipebook-day2-render` and apply the **free** Blueprint. No Render credential or outbound deployment identity is available in this workspace.
2. Render runs the checksum-pinned Gunicorn WSGI app behind managed HTTPS. `/health` identifies the service; it does not prove extraction. The free plan can sleep; allow cold-start time and retry without upgrading automatically.
3. Configure approved publisher hostnames and optional social API credentials in **Render Environment**, never the APK/source. Render generates a private service token; API credentials remain server-side.
4. Set GitHub Actions variable `RECIPEBOOK_BACKEND_URL` to the actual URL shown by Render, secret `RECIPEBOOK_SERVICE_TOKEN` to that service token, and variable `RECIPEBOOK_LIVE_RECIPE_URL` to a real permitted complete recipe source. See the linked guide for exact UI steps.
5. The URL is compiled into BuildConfig. Normal users do **not** manually enter a service URL. A private prototype still needs its service access token once, stored AES-GCM encrypted with Android Keystore and bound to the exact URL. Platform keys are never entered on the phone. Consumer multi-user login is not implemented.

A published URL overrides stale developer endpoint preferences; an old token is never forwarded to a different service. Cleartext and backend redirects are refused. Corrupt/key-invalidated credentials require reconnection instead of plaintext fallback.

## GitHub Actions APK and real verification

The workflow runs on main, PRs to main, delivery branches including `codex/recipebook-day2-render`, and manual dispatch. It uses Ubuntu 24.04, JDK 21, Android SDK 35, checksum-pinned Gradle wrapper and immutable action pins with read-only repository permissions. Backend tests, JVM tests, lint and `assembleDebug` must succeed.

A configured non-PR run then checks the **actual deployed HTTPS endpoint** and runs `LiveBackendImportTest`: production Android import client → real authenticated backend → real permitted source → actual recipe parsing → real Room save/read. It checks the APK's default URL too. That live test must run and pass with **zero skips**. Mock provider fixtures, health alone or APK compilation cannot satisfy it.

- **RecipeBook-Debug-APK**: uploaded only after live verification succeeds; requested retention 30 days. A configured service with a failed live test fails the job and uploads no connected APK.
- **RecipeBook-Debug-APK-LocalOnly**: an explicitly unverified build without configured live access (or a PR without secrets). This is not evidence of working automatic import; do not distribute it as a connected build.

After owner configuration, open **Actions → Android build → Run workflow → codex/recipebook-day2-render**. Wait for green checks, especially **Verify live HTTPS import with the production Android client** and **Upload debug APK**. Open that run's **Artifacts**, download **RecipeBook-Debug-APK**, unzip `app-debug.apk`, and install version **0.2.2**. The exact download does not exist until a real upload succeeds. No hosted run/upload has been verified from this workspace.

For phones already containing saved recipes, use the **same signing key** for an in-place upgrade. Do not uninstall to work around a debug-key mismatch; uninstalling/clearing storage deletes the Room catalogue and no export/sync feature exists. Fresh GitHub runner debug keys may differ. No recipe data is deleted by these source changes.

## Local checks (not deployed verification)

Use JDK 17/21, Android Platform 35 and Build Tools 35.0.0:

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
python3 -m unittest discover -s server/tests -v
```

`LiveBackendImportTest` explicitly skips when real deployment variables are absent. That skip means **unverified**, not a passing live import. The CI live step sets `RECIPEBOOK_REQUIRE_LIVE=true`, validates all settings, reruns only that test, and rejects any skip.

In the prepared cloud workspace:

```sh
export JAVA_HOME=/workspace/android-tools/jdk-21.0.13+9
export ANDROID_HOME=/workspace/android-tools/sdk
export GRADLE_USER_HOME=/workspace/android-tools/gradle-home
export JAVA_TOOL_OPTIONS='-Dhttp.proxyHost=proxy -Dhttp.proxyPort=8080 -Dhttps.proxyHost=proxy -Dhttps.proxyPort=8080 -Djavax.net.ssl.trustStore=/etc/ssl/certs/java/cacerts'
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Proxy/CA settings are specific to this cloud machine, not normal GitHub runners. No verification is disabled. Website fetches fail closed under an unspecified inherited proxy; Render egress must be checked by the actual live test. Render installs [server/requirements.txt](server/requirements.txt) with hashes; no Docker or paid database is required.

## Data, parsing and safety

Recipe quantities and units are preserved in ingredient lines as supplied, including fractions. Recipes are not generated or converted. Website JSON supports Recipe graphs, ingredient arrays, nested HowTo steps/sections, author, servings and times. Missing metadata, robots denial, known paywalls, inaccessible content, unknown publishers, private/reserved DNS, redirects and unsupported encoding have explicit failure reasons. A publisher being public is not a blanket authorization to scrape it.

API 26+ devices retain saved recipes across normal restarts and compatible signed updates. Room v1 and backup/device-transfer exclusions are retained. No separate raw pasted caption is stored. Search uses literal normalized title/ingredient text, including Unicode and `%`/`_` without SQL wildcard behavior. Images require explicit rights configuration and opt-in loading; the backend does not download them. Internet is the only system network permission; no camera/storage permission is added. Request URLs, source bodies and tokens are not access-logged.

## Key files

- `render.yaml`, `server/requirements.txt`, `server/wsgi.py`: free Render deployment and bounded production API.
- `server/website.py`: allowlisted, robots-aware, public-IP-pinned Recipe JSON-LD connector.
- `server/recipebook_service.py`: existing official social adapters and local development handler.
- `docs/RENDER_DEPLOYMENT.md`: exact owner account/authorization/configuration steps and pending verification checklist.
- `server/check_live_config.py`, `LiveBackendImportTest`: actual deployment checks required before connected-artifact publication.
- `data/settings`, `data/extraction`, `data/storage`, ViewModels/Compose screens: preserved secure connection, extraction and Room catalogue flow.

No live URL is recorded because no service is deployed yet. Provide the real public URL after owner deployment, and configure secrets securely in Render/GitHub settings; never paste secret values in chat.

## Latest local evidence

Local checks: **75 Android/JVM tests passed**, **1 live-deployment test skipped because no real service is configured**, **38 backend tests passed**, lint with no issues, actionlint passed, the free-only Blueprint/YAML/artifact gate validated, and debug APK 0.2.2 built/signature-verified. The real Gunicorn production entry point was started locally and its health/auth/disabled-publisher responses checked over loopback HTTP. Those results do not establish Render HTTPS access or successful live automatic recipe extraction. The live verification and connected artifact remain blocked on owner deployment/configuration, as listed in the deployment guide.
