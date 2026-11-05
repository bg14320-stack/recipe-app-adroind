"""Permission-gated, robots-aware Recipe JSON-LD access. No browser, login or anti-bot bypass."""
from __future__ import annotations

import http.client
import ipaddress
import json
import os
import re
import socket
import ssl
import threading
import time
from html.parser import HTMLParser
from urllib.parse import urlsplit
from urllib.robotparser import RobotFileParser


class WebsiteFailure(Exception):
    def __init__(self, status, code):
        self.status, self.code = status, code


def public_addresses(host):
    try:
        addresses = sorted({item[4][0] for item in socket.getaddrinfo(host, 443, type=socket.SOCK_STREAM)})
    except OSError:
        raise WebsiteFailure(422, "website_unreachable") from None
    if not addresses or any(not ipaddress.ip_address(address).is_global for address in addresses):
        raise WebsiteFailure(422, "website_private_address")
    return addresses


class PinnedConnection(http.client.HTTPSConnection):
    def __init__(self, host, address):
        super().__init__(host, timeout=15, context=ssl.create_default_context())
        self.address = address

    def connect(self):
        # Connect to the vetted IP, retaining original-host SNI/certificate verification and Host header.
        raw = socket.create_connection((self.address, 443), self.timeout)
        try:
            self.sock = self._context.wrap_socket(raw, server_hostname=self.host)
        except Exception:
            raw.close()
            raise


def fetch_page(host, path, addresses, limit):
    # Never bypass an inherited egress proxy. A policy-aware connector is required there.
    if any(os.environ.get(name) for name in ("HTTP_PROXY", "http_proxy", "HTTPS_PROXY", "https_proxy", "ALL_PROXY", "all_proxy")):
        raise WebsiteFailure(503, "website_egress_not_configured")
    connection = PinnedConnection(host, addresses[0])
    try:
        connection.request("GET", path, headers={"Host": host, "User-Agent": "RecipeBook/0.2.2", "Accept-Encoding": "identity", "Accept": "text/html,application/json,text/plain"})
        response = connection.getresponse()
        data = response.read(limit + 1)
        if len(data) > limit:
            raise WebsiteFailure(422, "source_text_too_large")
        if response.getheader("Content-Encoding", "identity").lower() not in ("", "identity"):
            raise WebsiteFailure(422, "website_encoding_unsupported")
        return response.status, response.getheader("Content-Type", ""), data.decode("utf-8-sig", errors="strict")
    except WebsiteFailure:
        raise
    except UnicodeDecodeError:
        raise WebsiteFailure(422, "website_encoding_unsupported") from None
    except (OSError, http.client.HTTPException):
        raise WebsiteFailure(422, "website_unreachable") from None
    finally:
        connection.close()


class RecipeScripts(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=False)
        self.collecting = False
        self.current = []
        self.length = 0
        self.scripts = []

    def handle_starttag(self, tag, attrs):
        if tag.lower() == "script":
            self.collecting = (dict(attrs).get("type") or "").lower().split(";")[0] == "application/ld+json"
            self.current, self.length = [], 0

    def handle_data(self, data):
        if self.collecting:
            self.length += len(data)
            if self.length <= 200_000:
                self.current.append(data)

    def handle_endtag(self, tag):
        if tag.lower() == "script" and self.collecting:
            if self.length <= 200_000 and len(self.scripts) < 10:
                self.scripts.append("".join(self.current))
            self.collecting = False
            self.current = []


def find_recipe(value, depth=0):
    if depth > 20:
        return None
    if isinstance(value, dict):
        types = value.get("@type", [])
        types = [types] if isinstance(types, str) else types
        if isinstance(types, list) and any(t in ("Recipe", "https://schema.org/Recipe", "http://schema.org/Recipe") for t in types):
            return value
        children = value.values()
    elif isinstance(value, list):
        children = value
    else:
        return None
    return next((found for child in children if (found := find_recipe(child, depth + 1)) is not None), None)


def contains_paywall(value, depth=0):
    if depth > 20:
        return True
    if isinstance(value, dict):
        if value.get("isAccessibleForFree") in (False, "false", "False"):
            return True
        return any(contains_paywall(child, depth + 1) for child in value.values())
    if isinstance(value, list):
        return any(contains_paywall(child, depth + 1) for child in value)
    return False


class InlineText(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.parts = []
        self.hidden = 0
    def handle_starttag(self, tag, attrs):
        if tag in ("script", "style"):
            self.hidden += 1
        elif not self.hidden and tag in ("br", "p", "li"):
            self.parts.append("\n")
    def handle_endtag(self, tag):
        if tag in ("script", "style"):
            self.hidden = max(0, self.hidden - 1)
        elif not self.hidden and tag in ("p", "li"):
            self.parts.append("\n")
    def handle_data(self, data):
        if not self.hidden:
            self.parts.append(data)


def clean_metadata(value, depth=0, key=""):
    if depth > 20:
        raise WebsiteFailure(422, "source_text_too_large")
    if isinstance(value, dict):
        return {k: clean_metadata(v, depth + 1, k) for k, v in value.items()}
    if isinstance(value, list):
        return [clean_metadata(v, depth + 1, key) for v in value]
    if isinstance(value, str) and key not in ("image", "url", "@id", "@type"):
        text = InlineText()
        text.feed(value)
        return "\n".join(" ".join(line.split()) for line in "".join(text.parts).splitlines() if line.strip())
    return value


def recipe_from_html(text, allow_images=False):
    parser = RecipeScripts()
    parser.feed(text)
    for script in parser.scripts:
        try:
            data = json.loads(script)
            if contains_paywall(data):
                raise WebsiteFailure(422, "website_access_denied")
            recipe = find_recipe(data)
        except (ValueError, RecursionError):
            continue
        if recipe is None:
            continue
        fields = {"@type", "name", "recipeIngredient", "recipeInstructions", "prepTime", "cookTime", "recipeYield", "author"}
        if allow_images:
            fields.add("image")
        result = {key: value for key, value in recipe.items() if key in fields}
        encoded = json.dumps(clean_metadata(result), ensure_ascii=False)
        if len(encoded) > 40_000:
            raise WebsiteFailure(422, "source_text_too_large")
        return encoded
    raise WebsiteFailure(422, "website_no_recipe_metadata")


_host_lock = threading.Lock()
_last_fetch = {}


def extract_website(url):
    parsed = urlsplit(url)
    host = parsed.hostname or ""
    allowed = {item.strip().lower() for item in os.environ.get("RECIPEBOOK_WEBSITE_HOSTS", "").split(",") if item.strip()}
    if host not in allowed:
        raise WebsiteFailure(422, "website_not_enabled")
    # Do not turn allowlisted publishers into proxies for platform restrictions.
    if parsed.scheme != "https" or parsed.username is not None or parsed.password is not None or parsed.port is not None or parsed.netloc.lower() != host or parsed.fragment:
        raise WebsiteFailure(422, "unsupported_url")
    addresses = public_addresses(host)  # Reject all mixed/private/reserved DNS answers, then pin for both requests.
    status, robots_type, robots = fetch_page(host, "/robots.txt", addresses, 64_000)
    if status == 404:
        rules = None
    elif status == 200:
        if not robots_type.lower().startswith("text/plain"):
            raise WebsiteFailure(422, "website_robots_unavailable")
        rules = RobotFileParser()
        rules.parse(robots.splitlines())
        if not rules.can_fetch("RecipeBook", url):
            raise WebsiteFailure(422, "website_robots_denied")
    else:
        raise WebsiteFailure(422, "website_robots_unavailable")
    delay = (rules.crawl_delay("RecipeBook") if rules else 0) or 0
    with _host_lock:
        now = time.monotonic()
        if now - _last_fetch.get(host, float("-inf")) < delay:
            raise WebsiteFailure(429, "website_crawl_delay")
        _last_fetch[host] = now
    path = parsed.path + ("?" + parsed.query if parsed.query else "")
    status, content_type, html = fetch_page(host, path, addresses, 1_000_000)
    if 300 <= status < 400:
        raise WebsiteFailure(422, "website_redirect_not_followed")
    if status in (401, 403, 429):
        raise WebsiteFailure(429 if status == 429 else 422, "website_access_denied")
    if status != 200 or not content_type.lower().startswith("text/html"):
        raise WebsiteFailure(422, "website_unavailable")
    return {"text": recipe_from_html(html, os.environ.get("RECIPEBOOK_ALLOW_IMAGES") == "true"),
            "provenance": "Website structured recipe metadata"}
