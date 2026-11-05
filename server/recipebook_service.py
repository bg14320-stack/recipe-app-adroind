"""Optional single-user official-API gateway. Bind only to loopback behind HTTPS.

No scraping, URL fetching, unofficial transcript tools, or arbitrary redirects.
Provider credentials are read on the server only and never returned to Android.
"""
from __future__ import annotations

import hmac
import html
import json
import os
import re
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.error import HTTPError, URLError
from urllib.parse import parse_qs, urlencode, urlsplit, quote
from urllib.request import Request, build_opener, HTTPRedirectHandler
from server.website import extract_website, WebsiteFailure

MAX_BYTES = 200_000


class ImportFailure(Exception):
    def __init__(self, status: int, code: str):
        self.status, self.code = status, code


class NoRedirects(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        raise ImportFailure(502, "provider_redirect_not_allowed")


def read_text(url: str, headers: dict | None = None) -> str:
    """Only fixed official-host API URLs are passed here; never social webpages."""
    try:
        with build_opener(NoRedirects).open(Request(url, headers=headers or {}), timeout=15) as response:
            data = response.read(MAX_BYTES + 1)
            if len(data) > MAX_BYTES:
                raise ImportFailure(502, "provider_response_too_large")
            return data.decode("utf-8-sig")
    except ImportFailure:
        raise
    except HTTPError as error:
        # Read only bounded error JSON to identify quota failures; never return upstream text/URLs.
        quota = False
        try:
            body = json.loads(error.read(8192))
            reasons = body.get("error", {}).get("errors", [])
            quota = any(e.get("reason") in {"quotaExceeded", "dailyLimitExceeded", "rateLimitExceeded"} for e in reasons)
        except (ValueError, TypeError, AttributeError):
            pass
        raise ImportFailure(429 if error.code == 429 or quota else 422,
                            "provider_quota_exceeded" if quota else "provider_access_unavailable") from None
    except (URLError, TimeoutError, ValueError, OSError):
        raise ImportFailure(502, "provider_unavailable") from None


def read_json(url: str, headers: dict | None = None) -> dict:
    try:
        result = json.loads(read_text(url, headers))
        if not isinstance(result, dict):
            raise ValueError()
        return result
    except (ValueError, TypeError):
        raise ImportFailure(502, "invalid_provider_response") from None


def caption_text(vtt: str) -> str:
    """Remove only WEBVTT timing/markup; do not summarize or invent spoken recipe details."""
    lines = []
    for block in re.split(r"\n\s*\n", vtt.replace("\r\n", "\n")):
        cue = block.strip().splitlines()
        if not cue or cue[0].startswith(("WEBVTT", "NOTE", "STYLE", "REGION")):
            continue
        timing = next((i for i, line in enumerate(cue) if "-->" in line), None)
        if timing is None:
            continue
        # Numeric cue identifiers before timing are omitted; numeric spoken text is preserved.
        for raw in cue[timing + 1:]:
            line = html.unescape(re.sub(r"<[^>]*>", "", raw)).strip()
            if line and (not lines or lines[-1] != line):
                lines.append(line)
    text = "\n".join(lines)
    if len(text) > 40_000:
        raise ImportFailure(422, "source_text_too_large")
    return text


def authorized_youtube_captions(video: str, token: str) -> str:
    headers = {"Authorization": "Bearer " + token}
    tracks = read_json("https://www.googleapis.com/youtube/v3/captions?" + urlencode({"part": "snippet", "videoId": video}), headers)
    available = [track for track in tracks.get("items", []) if not track.get("snippet", {}).get("isDraft", False)]
    language = os.environ.get("YOUTUBE_CAPTION_LANGUAGE", "en")
    available.sort(key=lambda track: track.get("snippet", {}).get("language") != language)
    if not available:
        return ""
    track_id = available[0].get("id", "")
    if not isinstance(track_id, str) or not track_id or len(track_id) > 512:
        raise ImportFailure(502, "invalid_provider_response")
    return caption_text(read_text("https://www.googleapis.com/youtube/v3/captions/" + quote(track_id, safe="") + "?tfmt=vtt", headers))


HOSTS = {
    "instagram.com": "instagram", "www.instagram.com": "instagram",
    "youtube.com": "youtube", "www.youtube.com": "youtube", "m.youtube.com": "youtube", "youtu.be": "youtube",
    "pinterest.com": "pinterest", "www.pinterest.com": "pinterest", "pin.it": "pinterest",
}


def identify(url: str) -> tuple[str, object]:
    if not isinstance(url, str) or len(url) > 4096 or any(c.isspace() or ord(c) < 32 or ord(c) == 127 for c in url) or "\\" in url:
        raise ImportFailure(422, "invalid_url")
    try:
        u = urlsplit(url)
        host = (u.hostname or "").lower()
        if u.scheme != "https" or u.username is not None or u.password is not None or u.port is not None or u.netloc.lower() != host or u.path in ("", "/"):
            raise ValueError()
    except ValueError:
        raise ImportFailure(422, "unsupported_url") from None
    platform = HOSTS.get(host)
    if platform is None:
        if any(name in host for name in ("instagram", "youtube", "pinterest", "youtu", "pin.it")) or host.startswith("xn--") or ".xn--" in host:
            raise ImportFailure(422, "unsupported_url")
        if not re.fullmatch(r"[a-z0-9-]+(?:\.[a-z0-9-]+)+", host) or host.endswith((".local", ".internal", ".localhost", ".test", ".invalid")):
            raise ImportFailure(422, "unsupported_url")
        platform = "website"
    return platform, u


def config(name: str) -> str:
    value = os.environ.get(name, "")
    if not value:
        raise ImportFailure(503, "platform_not_configured")
    return value


def content(text: str, title: str = "", author: str = "", image: str = "", provenance: str = "Official API source text") -> dict:
    if not isinstance(text, str) or not text.strip():
        raise ImportFailure(422, "no_recipe_text_available")
    if len(text) > 40_000:
        raise ImportFailure(422, "source_text_too_large")
    # Image rights are a deployment decision, not something an API response proves.
    permitted_image = image if os.environ.get("RECIPEBOOK_ALLOW_IMAGES") == "true" and isinstance(image, str) and image.startswith("https://") else ""
    return {"text": text, "title": title[:200] if isinstance(title, str) else "", "author": author[:300] if isinstance(author, str) else "", "imageUrl": permitted_image, "provenance": provenance}


class YouTubeAdapter:
    def fetch(self, u) -> dict:
        if u.hostname == "youtu.be":
            video = u.path.strip("/")
        elif u.path == "/watch":
            video = parse_qs(u.query).get("v", [""])[0]
        else:
            match = re.fullmatch(r"/(?:shorts|embed)/([A-Za-z0-9_-]{11})/?", u.path)
            video = match[1] if match else ""
        if not re.fullmatch(r"[A-Za-z0-9_-]{11}", video):
            raise ImportFailure(422, "unsupported_video_url")
        token = os.environ.get("YOUTUBE_OAUTH_ACCESS_TOKEN", "")
        key = os.environ.get("YOUTUBE_API_KEY", "")
        if not key and not token:
            raise ImportFailure(503, "platform_not_configured")
        params = {"part": "snippet", "id": video}
        if key:
            params["key"] = key
        headers = {"Authorization": "Bearer " + token} if token else {}
        data = read_json("https://www.googleapis.com/youtube/v3/videos?" + urlencode(params), headers)
        items = data.get("items", [])
        if not items:
            raise ImportFailure(422, "video_unavailable")
        snippet = items[0].get("snippet", {})
        # Data API does not grant download access to arbitrary video captions/transcripts.
        thumbnails = snippet.get("thumbnails") or {}
        image = next((thumbnails[size].get("url", "") for size in ("maxres", "standard", "high", "medium", "default") if isinstance(thumbnails.get(size), dict)), "")
        description = snippet.get("description") or ""
        transcript = ""
        if token:
            try:
                transcript = authorized_youtube_captions(video, token)
            except ImportFailure:
                # An accessible description may still be useful if owner caption access is denied.
                if not description.strip():
                    raise
        text = "\n\n".join(part for part in (description, transcript) if part.strip())
        provenance = ("Official YouTube description + authorized captions" if description.strip() else "Official YouTube authorized captions") if transcript else "Official API source text"
        return content(text, snippet.get("title", ""), snippet.get("channelTitle", ""), image, provenance)


class PinterestAdapter:
    def fetch(self, u) -> dict:
        # Never resolve shorteners or follow a website redirect to scrape the destination.
        match = re.fullmatch(r"/pin/(\d+)/?", u.path) if u.hostname != "pin.it" else None
        if not match:
            raise ImportFailure(422, "paste_full_pin_url_or_text")
        data = read_json("https://api.pinterest.com/v5/pins/" + match[1], {"Authorization": "Bearer " + config("PINTEREST_ACCESS_TOKEN")})
        media = data.get("media") or {}
        images = media.get("images") or {}
        image = next((v.get("url", "") for v in images.values() if isinstance(v, dict)), "")
        owner = data.get("board_owner") or {}
        return content(data.get("description", ""), data.get("title", ""), owner.get("username", ""), image)


class InstagramAdapter:
    def fetch(self, u) -> dict:
        if not re.fullmatch(r"/(?:p|reel|reels)/[A-Za-z0-9_-]+/?", u.path):
            raise ImportFailure(422, "unsupported_instagram_url")
        token = config("INSTAGRAM_ACCESS_TOKEN")
        user_id = config("INSTAGRAM_USER_ID")
        version = config("INSTAGRAM_GRAPH_VERSION")
        if not user_id.isdigit() or not re.fullmatch(r"v\d+\.\d+", version):
            raise ImportFailure(503, "invalid_instagram_configuration")
        base = f"https://graph.instagram.com/{version}/{user_id}/media"
        query = {"fields": "id,caption,permalink,media_type,media_url,thumbnail_url,username", "limit": "100"}
        # Only media exposed for this authorized professional account, bounded to 3 pages.
        for _ in range(3):
            data = read_json(base + "?" + urlencode(query), {"Authorization": "Bearer " + token})
            for media in data.get("data", []):
                permalink = urlsplit(media.get("permalink", ""))
                if permalink.hostname in {"instagram.com", "www.instagram.com"} and permalink.path.rstrip("/") == u.path.rstrip("/"):
                    image = media.get("media_url", "") if media.get("media_type") == "IMAGE" else media.get("thumbnail_url", "")
                    return content(media.get("caption", ""), author=media.get("username", ""), image=image)
            after = data.get("paging", {}).get("cursors", {}).get("after")
            if not after or not data.get("paging", {}).get("next"):
                break
            query["after"] = after  # Rebuild fixed-host URL; never fetch paging.next.
        raise ImportFailure(422, "media_not_in_authorized_account")


class WebsiteAdapter:
    def fetch(self, u):
        try:
            return extract_website(u.geturl())
        except WebsiteFailure as failure:
            raise ImportFailure(failure.status, failure.code) from None


ADAPTERS = {"website": WebsiteAdapter(), "youtube": YouTubeAdapter(), "pinterest": PinterestAdapter(), "instagram": InstagramAdapter()}


def extract(url: str) -> dict:
    platform, parsed = identify(url)
    return ADAPTERS[platform].fetch(parsed)


class Handler(BaseHTTPRequestHandler):
    # Single-user service limit; a public deployment also requires gateway-level limits.
    limiter_lock = threading.Lock()
    request_times: list[float] = []

    def setup(self):
        super().setup()
        self.connection.settimeout(20)

    def log_message(self, format, *args):
        pass  # Never log URLs, source text, tokens, headers, or request bodies.

    def respond(self, status, payload):
        body = json.dumps(payload).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path == "/health": self.respond(200, {"status": "ok"})
        else: self.respond(404, {"error": "not_found"})

    def do_POST(self):
        try:
            if self.path != "/v1/extract": raise ImportFailure(404, "not_found")
            expected = os.environ.get("RECIPEBOOK_SERVICE_TOKEN", "")
            auth = self.headers.get("Authorization", "")
            if not expected: raise ImportFailure(503, "service_not_configured")
            if not hmac.compare_digest(auth.encode(), ("Bearer " + expected).encode()): raise ImportFailure(401, "unauthorized")
            with self.limiter_lock:
                now = time.monotonic()
                self.request_times[:] = [t for t in self.request_times if now - t < 60]
                if len(self.request_times) >= 20: raise ImportFailure(429, "rate_limited")
                self.request_times.append(now)
            try: length = int(self.headers.get("Content-Length", "0"))
            except ValueError: raise ImportFailure(400, "invalid_length") from None
            if not 0 < length <= 16_384: raise ImportFailure(413, "invalid_body_size")
            if self.headers.get("Content-Type", "").split(";")[0].strip() != "application/json": raise ImportFailure(415, "json_required")
            payload = json.loads(self.rfile.read(length))
            if not isinstance(payload, dict) or set(payload) != {"url"}: raise ImportFailure(400, "url_required")
            self.respond(200, extract(payload["url"]))
        except ImportFailure as failure: self.respond(failure.status, {"error": failure.code})
        except (ValueError, TypeError): self.respond(400, {"error": "invalid_request"})
        except Exception: self.respond(502, {"error": "provider_unavailable"})


def main():
    if len(os.environ.get("RECIPEBOOK_SERVICE_TOKEN", "")) < 32:
        raise SystemExit("Set a random RECIPEBOOK_SERVICE_TOKEN of at least 32 characters in server configuration.")
    # A TLS reverse proxy is mandatory for Android access; no public HTTP bind.
    ThreadingHTTPServer(("127.0.0.1", int(os.environ.get("PORT", "8080"))), Handler).serve_forever()


if __name__ == "__main__": main()
