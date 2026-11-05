# Day 2 deployment: Render free prototype

**Current status: not deployed. No live backend URL is known. Actual live extraction has not passed. Day 2 is not declared complete, and no Day 3 work is included.**

The backend source exists. The installed error occurs because the build has no published `RECIPEBOOK_BACKEND_URL` and no deployed authenticated service. This branch adds a real Render WSGI entry point and deployment blueprint; it does not create an account or secretly provision hosting.

## 1. Create and authorize the accounts

1. Create/sign in to a Render account at https://dashboard.render.com/ using your own credentials. Never share passwords, API keys or tokens in chat.
2. In Render, choose **New → Blueprint** and connect GitHub. Authorize Render for **only the RecipeBook repository** when GitHub offers repository selection. For a private repository, this GitHub App authorization is required; a local Git connection alone does not authorize Render.
3. Select `bg14320-stack/recipe-app-adroind`, branch **codex/recipebook-day2-render**, and the root `render.yaml`. If the Blueprint screen initially reads main, change its branch before creating it. The required files are not on an older main branch until reviewed/merged.
4. Review the resource preview. It must create **one web service on plan Free**, with no database, disk, worker, add-on or paid service. The blueprint explicitly sets `plan: free`. **If Free is unavailable, asks for an upgrade, or the preview charges for hosting, stop; do not select a paid plan without approval.** No paid hosting has been authorized or enabled here.
5. Choose an exact publisher hostname for `RECIPEBOOK_WEBSITE_HOSTS`: a public recipe page you own, or a publisher whose terms permit this use. Include `www` if it is in the actual recipe URL. Use commas for several hosts, no scheme, path, wildcard or port. Unknown publishers remain blocked. Do not enable a site just to bypass its access rules.
6. Create/apply the Blueprint. Render generates `RECIPEBOOK_SERVICE_TOKEN` securely. Keep that token private. Automatic deploys are off; use **Manual Deploy** when you intentionally update this prototype.

If Blueprint branch selection is unavailable, create a **Web Service** from that repository/branch with these exact settings:

| Setting | Value |
| --- | --- |
| Runtime | Python |
| Plan | Free; stop if unavailable |
| Python version | `3.12.16` (`PYTHON_VERSION` environment variable) |
| Build command | `pip install --require-hashes --only-binary=:all: -r server/requirements.txt` |
| Start command | `gunicorn server.wsgi:application --bind 0.0.0.0:$PORT --workers 1 --threads 4 --timeout 90 --access-logfile /dev/null --error-logfile -` |
| Health check | `/health` |
| Auto deploy | Off |

Add `RECIPEBOOK_SERVICE_TOKEN` as a securely generated random value of at least 32 characters, plus `RECIPEBOOK_WEBSITE_HOSTS` and `RECIPEBOOK_ALLOW_IMAGES=false` in Render Environment. Render-generated secret values or a local `secrets.token_urlsafe(40)` value are suitable; never commit them. The non-loopback WSGI listener is intended only behind Render's managed HTTPS ingress, not as a public plaintext service on a VM. The older loopback development handler remains available for local use.

## 2. Verify hosting and record the real URL

1. Wait for Render to report **Live**; inspect build/start logs if it fails. A local test or a Blueprint file is not proof of deployment.
2. Copy the **actual HTTPS URL displayed by Render**. Do not assume a hostname based on the service name. No placeholder `.onrender.com` address in this repository is a live service.
3. Open that URL followed by `/health` in a browser. Expect JSON with `status: ok`, `service: recipebook`, `apiVersion: 1`, and a valid TLS certificate. This checks process/HTTPS readiness only, not recipe extraction.
4. Free services may sleep after inactivity and take roughly a minute or longer to wake. The client allows a longer timeout and offers retry. There is no uptime guarantee and no automatic paid upgrade.
5. Record the deployed URL in the `RECIPEBOOK_BACKEND_URL` GitHub variable in the next step. Add an actual deployment/test result to this document only after observing it. Currently the URL remains **not deployed / unknown**.

## 3. Connect the APK without a manual service URL

In GitHub → the repository → **Settings → Secrets and variables → Actions**:

- **Variable** `RECIPEBOOK_BACKEND_URL`: the actual Render HTTPS base URL, without `/v1/extract`, credentials or query parameters. This public address is compiled into BuildConfig. It is not a secret.
- **Secret** `RECIPEBOOK_SERVICE_TOKEN`: copy the generated service token from Render using its secure value UI. It is passed only to the runtime live test, never to an APK build field.
- **Variable** `RECIPEBOOK_LIVE_RECIPE_URL`: the actual complete public recipe-page/post URL you are permitted to import. For the lowest-cost first verification, use an approved website with complete schema.org Recipe JSON-LD; it needs no social API key.

Ordinary users do **not** type a backend URL in a verified build. The compiled public URL overrides stale developer URL preferences, without forwarding their old token. This is still a **private single-user prototype**: its owner enters the service access token once under Import connection. It is encrypted with Android Keystore. No social API key is entered on the phone. A consumer login/authentication system is not implemented; a service token must not be hardcoded to pretend one exists.

## 4. Run the actual HTTPS import verification and produce the APK

1. Open **Actions → Android build → Run workflow**.
2. Choose branch **codex/recipebook-day2-render**. Do not choose an old main/Day 1 run.
3. The workflow runs backend tests, Android JVM tests, lint and the debug build. A local live-test skip is explicitly reported as unverified.
4. With the real backend URL configured on a non-PR run, the live step checks the actual HTTPS health endpoint, then runs `LiveBackendImportTest` with the production Android import client. It makes a real authenticated request to `/v1/extract`, parses source-derived recipe fields and writes/reads the resulting recipe through real Room. No provider responses are mocked in this test. It also checks that the APK BuildConfig uses that same actual URL. This is a JVM/Robolectric network test, not a physical-device visual test.
5. That step fails if credentials, permissions, network, publisher rules, required recipe fields, or persistence fail. It must execute **one passing test with zero skips**, not just compile or return health OK.
6. Only after that test passes does the workflow upload **RecipeBook-Debug-APK** (30-day retention). A configured URL with failed verification fails the job and uploads no connected artifact.
7. Runs without configured live access, and PR runs where secrets are deliberately withheld, can produce **RecipeBook-Debug-APK-LocalOnly**. That artifact is not evidence of working automatic import and should not be distributed as a connected build.
8. Open the successful run → **Artifacts → RecipeBook-Debug-APK**, download/extract the ZIP, and install `app-debug.apk` (version **0.2.2**). Use the same signing key for an in-place upgrade. **Do not uninstall an app containing needed saved recipes to bypass a signature mismatch.** Room schema v1 remains unchanged; fresh GitHub runner debug signing keys may differ from the installed key.
9. On the phone, save the private prototype's service token (URL is already set), import the same real source, review/save it, restart the app and verify the saved recipe. Check quantity/unit text and source attribution against the original. This physical-device step is separate from the automated live test.

The first successful source verifies **only that source/platform**. Repeat with an authorized source from each intended social integration after configuring its credentials, and record each result. Do not describe other platforms as verified based on a single website import.

## 5. Enable social APIs only when authorized

Add provider secrets under **Render Environment**, not GitHub build variables or APK fields:

| Platform | Required setup | Real limitation |
| --- | --- | --- |
| YouTube videos/Shorts | Google Cloud project, YouTube Data API v3 enabled, `YOUTUBE_API_KEY` restricted to that API; or authorized `YOUTUBE_OAUTH_ACCESS_TOKEN` | Public descriptions can be read when available; they may not contain a full recipe. Official caption downloads require appropriate owner/editor OAuth permissions, not just an API key. Additional caption calls consume quota. |
| Instagram posts/Reels | Meta developer app, eligible professional account, authorized `INSTAGRAM_ACCESS_TOKEN`, `INSTAGRAM_USER_ID`, currently supported `INSTAGRAM_GRAPH_VERSION`; appropriate Instagram Login permissions/app approval | Only media exposed to the authorized professional account, bounded to 300 records; not arbitrary creators' private/consumer content. Hosting does not remove this restriction. |
| Pinterest | Pinterest developer app, approved OAuth token with appropriate `pins:read` scope in `PINTEREST_ACCESS_TOKEN` | Only accessible authorized Pins using a full numeric Pin URL. Short-link redirects and protected pages are not scraped. |

See [server/README.md](../server/README.md) for official documentation links and token lifecycle duties. Do not enable paid API/AI services. The implementation does not use paid AI, video analysis, login bypass, anti-bot bypass or generated recipe facts.

## Website policy and remaining limits

Recipe websites require exact configured publisher hostnames, public-only DNS results pinned through TLS, allowed robots rules, a directly accessible HTTPS HTML page, and schema.org Recipe metadata. Known machine-readable paywalls, login/403/429 responses, redirects, unknown publishers, compressed responses not honoring identity encoding, private/reserved destinations and incomplete metadata are explicit failures/fallbacks. This importer does not infer recipes from arbitrary article text.

Inherited outbound proxies are never bypassed. The website connector fails closed in a proxied environment because it cannot guarantee IP pinning through an unspecified proxy. Standard Render runtime egress must be verified by the live test; if your host injects an egress proxy, a policy-aware pinned connector is still required. Social API routes retain their supported proxy behavior.

Names, ingredient quantities/units, servings and instructions come from source metadata/text. Ingredient lines are preserved as written; units are not guessed or converted. Missing facts remain missing. Render has no database in this prototype: the user's recipes stay in the existing app-private Room database on the phone. No source URLs, bodies or tokens are written to backend request logs.

## Current evidence checklist

- [x] Backend source and Render free blueprint prepared.
- [x] Production Gunicorn WSGI startup, health, auth rejection and disabled-publisher errors exercised locally.
- [ ] Owner's Render/GitHub authorization completed.
- [ ] Actual Render HTTPS URL recorded and verified.
- [ ] Real permitted source imported by the live Android-client test.
- [ ] Connected GitHub Actions APK artifact uploaded and downloaded.
- [ ] Phone import/save/reopen verified against that deployment.

Unchecked items remain blockers. No deployed URL or successful live import is claimed.

## Local checks recorded for this preparation

75 Android/JVM tests passed, with the single unconfigured live test explicitly skipped; 38 backend tests passed; Android lint has no issues; actionlint and Blueprint field checks passed; local debug APK 0.2.2/signature verified. Production Gunicorn startup and its health/auth/disabled-publisher responses were tested over local HTTP. None of these is a deployed Render HTTPS or real source-import result. No hosting was provisioned and no paid resources were enabled.
