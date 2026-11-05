# RecipeBook backend — Render free prototype

**Not deployed. No live URL or successful live recipe import is verified.**

Follow [the complete owner deployment guide](../docs/RENDER_DEPLOYMENT.md) for Render account/GitHub authorization, the free Blueprint, secure variables, HTTPS verification and the gated APK workflow. The production entry point is `server.wsgi:application`; the old loopback handler is for local development. No paid service is enabled.

Approved public recipe websites are now supported through `server.website`: exact permitted hostnames in `RECIPEBOOK_WEBSITE_HOSTS`, robots compliance, pinned public DNS/TLS, bounded HTML/JSON-LD, no redirects or protected-content bypass. Recipe quantities/units are preserved as source text. Inherited egress proxies are not bypassed; website access fails closed there. The Render live test must verify the actual host route.

## Access and platform limits

| Adapter | Official source | Configuration / actual limits |
| --- | --- | --- |
| YouTube | Data API v3 `videos.list(part=snippet)` | `YOUTUBE_API_KEY` or an authorized `YOUTUBE_OAUTH_ACCESS_TOKEN`, with YouTube Data API enabled. Reads title, channel and description for accessible 11-character video IDs, including Shorts. An optional owner-authorized OAuth token also enables official captions.list / captions.download (`tfmt=vtt`); an API key alone does not grant transcript download. It never downloads video. |
| Instagram | Instagram API with Instagram Login, `/{user-id}/media` | `INSTAGRAM_ACCESS_TOKEN`, `INSTAGRAM_USER_ID`, and currently supported `INSTAGRAM_GRAPH_VERSION` for your Meta app. Requires an eligible professional account and appropriate approved media-read access (`instagram_business_basic` for this login product, subject to current Meta requirements). Searches at most 3 pages / 300 returned media records for the source permalink. It cannot fetch arbitrary consumer/private accounts, other creators' Reels, or content outside the authorized account's accessible media. |
| Pinterest | API v5 `GET /pins/{pin_id}` | `PINTEREST_ACCESS_TOKEN`, Pinterest developer app access and appropriate `pins:read` permissions. Only Pins the authorized app/account may read. A full numeric `/pin/{id}/` URL is required. `pin.it` links stay manual; no short-link redirects or website scraping are attempted. |

Descriptions/captions often do not contain a usable recipe. The app parses only supplied information, previews incomplete drafts, and requires source-backed title, ingredients and instructions before saving. No provider grants unrestricted access. If access, quotas, or information are missing, use the Android manual fallback. With `YOUTUBE_OAUTH_ACCESS_TOKEN`, captions.list/download request only tracks exposed to that authorized account (typically owner/editor access; consult current scopes, including youtube.force-ssl where applicable). `YOUTUBE_CAPTION_LANGUAGE` prefers an available track language (default en); no translation is requested. VTT timing and markup are stripped, preserving actual words and quantities. When caption access is denied but a description is accessible, that description remains usable. No captions/recipe are fabricated. OAuth refresh/revocation is the host operator's responsibility, and caption calls consume additional quota. Users may paste permitted transcripts as fallback; no unofficial downloader is included.

Official documentation (review current API versions, permissions, terms and pricing before deployment):

- https://developers.google.com/youtube/v3/docs/videos/list
- https://developers.google.com/youtube/v3/docs/captions/download (implemented only with proper OAuth authorization/ownership permissions)
- https://developers.facebook.com/docs/instagram-platform/instagram-api-with-instagram-login/
- https://developers.facebook.com/docs/instagram-platform/instagram-api-with-instagram-login/business-login
- https://developers.pinterest.com/docs/api/v5/pins-get/

## Local setup

Local development/adapters use Python 3.10+. Render uses pinned Python 3.12.16 and checksum-pinned Gunicorn 26.2.0 from requirements.txt; there are no paid AI calls. From the repository root:

```sh
python3 -m unittest discover -s server/tests -v
# Inject secrets using your host's secret manager or process environment, not Git.
python3 -m server.recipebook_service
```

The service deliberately refuses startup unless `RECIPEBOOK_SERVICE_TOKEN` is at least 32 characters. Generate a high-entropy token for your private single-user service (for example with `python3 -c 'import secrets; print(secrets.token_urlsafe(32))'`) and store it securely. Enter that **service** token in Android Import connection; it persists encrypted with Android Keystore, never in the APK. Platform tokens/API keys never leave the server. Tokens are never baked into builds, GitHub Actions artifacts, source files, or `BuildConfig`.

`server/.env.example` lists variable names, not values. The service does **not** load dotenv files automatically; use your deployment's secure environment injection. Configure only the adapters you need; others return HTTP 503 with `platform_not_configured`. `RECIPEBOOK_ALLOW_IMAGES=false` is the default; enabling it is a separate decision after confirming image reuse rights. API access alone does not establish those rights. Permitted API-supplied image/thumbnail URLs can be referenced when enabled; video content and thumbnails are never downloaded or generated by the server.

Run the service on loopback `127.0.0.1:8080` (or `PORT`). `/health` is a process-readiness check, not verification of platform access. `/v1/extract` accepts `POST` JSON `{"url":"https://..."}` and a Bearer service token. It returns source `text`, `title`, `author`, and an optionally permitted `imageUrl`. It does not generate a recipe or infer missing facts. `provenance` identifies when authorized YouTube captions were included. Known failure codes distinguish inaccessible account media, unsupported short Pin URLs, no source text, quota limits and missing configuration; the Android UI explains them. Error responses contain stable codes, not upstream exception text or credentials.

## Hosting and security requirements

A real HTTPS hostname with a valid certificate and reverse proxy is required before Android can use this service. The Android app explicitly rejects cleartext endpoints and does not follow backend redirects with its token. Never put this development HTTP listener on a public interface, disable TLS verification, or send platform tokens through the Android app. Enter only a service URL you trust; Android will send the source link to it when you explicitly request automatic import. Pasted fallback text stays on-device. Sharing a link is an explicit automatic import action and can contact the configured service.

`nginx.example.conf` illustrates TLS termination, a small body limit, rate limiting, and no request access logs. Replace its hostname and certificate paths and deploy under a supervised process/container. The Render Blueprint prepares managed HTTPS hosting once the owner authorizes deployment, but no service is provisioned here. A user identity system, credential refresh, monitoring and public multi-user operation remain outside this private prototype. For multiple users, replace the shared single-user service token with verified per-user OAuth/OIDC access and ownership-scoped platform grants. Add abuse protection, API quotas, resource limits, safe monitoring, and provider-specific retention/deletion procedures before public hosting.

The gateway bounds request/response sizes, timeouts and Instagram pagination; uses constant-time token comparisons; rejects lookalike/credential-bearing/custom-port URLs; constructs requests only to fixed official API hosts; refuses redirects; rate-limits its single-user endpoint; and does not log request bodies, source text, URLs or tokens. It never follows external links in captions, Pin links, or provider pagination URLs. Image references are not fetched by the server and are returned only with explicit rights configuration; Android loads them only after the user opts in.

Hosting and bandwidth may cost money. APIs have changing quotas, app-review/permission requirements, and possible commercial terms; no unlimited/free service is promised. There is no AI provider or AI charge. If you do not operate/configure a service, automatic attempts will clearly fail as unconfigured; the user may then choose the manual fallback.

For a managed cloud deployment, allow only required HTTPS destinations (`www.googleapis.com`, `api.pinterest.com`, `graph.instagram.com`) through the supported environment settings, and configure credentials securely on the **server**. Those domains and credentials are not configured in this development environment, so live requests cannot be claimed as tested. The website connector is deliberately unavailable under an unspecified proxy instead of bypassing it.
