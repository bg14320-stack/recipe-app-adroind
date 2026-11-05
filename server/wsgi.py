"""Bounded WSGI entry point for Render's HTTPS ingress; no request/body logging."""
import hmac
import json
import os
import threading
import time
from server.recipebook_service import ImportFailure, extract

_lock = threading.Lock()
_times = []


def application(environ, start_response):
    status = 200
    payload = {}
    try:
        path = environ.get("PATH_INFO", "")
        method = environ.get("REQUEST_METHOD", "")
        if path == "/health" and method == "GET":
            payload = {"status": "ok", "service": "recipebook", "apiVersion": 1}
        else:
            if path != "/v1/extract" or method != "POST":
                raise ImportFailure(404, "not_found")
            expected = os.environ.get("RECIPEBOOK_SERVICE_TOKEN", "")
            if len(expected) < 32:
                raise ImportFailure(503, "service_not_configured")
            if not hmac.compare_digest(environ.get("HTTP_AUTHORIZATION", "").encode(), ("Bearer " + expected).encode()):
                raise ImportFailure(401, "unauthorized")
            with _lock:
                now = time.monotonic()
                _times[:] = [t for t in _times if now - t < 60]
                if len(_times) >= 20:
                    raise ImportFailure(429, "rate_limited")
                _times.append(now)
            try:
                length = int(environ.get("CONTENT_LENGTH", "0"))
            except ValueError:
                raise ImportFailure(400, "invalid_length") from None
            if not 0 < length <= 16_384:
                raise ImportFailure(413, "invalid_body_size")
            if environ.get("CONTENT_TYPE", "").split(";")[0].strip() != "application/json":
                raise ImportFailure(415, "json_required")
            request = json.loads(environ["wsgi.input"].read(length))
            if not isinstance(request, dict) or set(request) != {"url"}:
                raise ImportFailure(400, "url_required")
            payload = extract(request["url"])
    except ImportFailure as failure:
        status, payload = failure.status, {"error": failure.code}
    except (ValueError, TypeError):
        status, payload = 400, {"error": "invalid_request"}
    except Exception:
        status, payload = 502, {"error": "provider_unavailable"}
    body = json.dumps(payload, ensure_ascii=False).encode()
    phrases = {200: "OK", 400: "Bad Request", 401: "Unauthorized", 404: "Not Found", 413: "Content Too Large", 415: "Unsupported Media Type", 422: "Unprocessable Content", 429: "Too Many Requests", 502: "Bad Gateway", 503: "Service Unavailable"}
    start_response(f"{status} {phrases.get(status, 'Error')}", [("Content-Type", "application/json; charset=utf-8"), ("Content-Length", str(len(body))), ("Cache-Control", "no-store"), ("X-Content-Type-Options", "nosniff")])
    return [body]
