"""Fail-closed preflight for a connected APK; never print URLs, tokens or source text."""
import json
import os
import sys
from urllib.parse import urlsplit
from urllib.request import Request, build_opener, HTTPRedirectHandler


class NoRedirects(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        raise ValueError("Health endpoint redirects are not accepted.")


def main():
    base = os.environ.get("RECIPEBOOK_BACKEND_URL", "")
    token = os.environ.get("RECIPEBOOK_SERVICE_TOKEN", "")
    source = os.environ.get("RECIPEBOOK_LIVE_RECIPE_URL", "")
    try:
        url = urlsplit(base)
        if url.scheme != "https" or not url.hostname or url.username or url.password or url.query or url.fragment:
            raise ValueError("Set the real Render HTTPS URL in the RECIPEBOOK_BACKEND_URL Actions variable.")
        if len(token) < 32:
            raise ValueError("Set RECIPEBOOK_SERVICE_TOKEN as a GitHub Actions secret from Render; never an APK build field.")
        if not source.startswith("https://"):
            raise ValueError("Set RECIPEBOOK_LIVE_RECIPE_URL to an actual permitted, complete recipe source.")
        with build_opener(NoRedirects).open(Request(base.rstrip("/") + "/health", headers={"User-Agent": "RecipeBook-deployment-check"}), timeout=120) as response:
            data = json.loads(response.read(8192))
        if data.get("service") != "recipebook" or data.get("apiVersion") != 1:
            raise ValueError("The HTTPS endpoint is not the expected RecipeBook API.")
    except ValueError as error:
        print("::error::" + str(error), file=sys.stderr)
        return 1
    except Exception:
        print("::error::The configured HTTPS health endpoint could not be verified. Check Render deployment and certificate status.", file=sys.stderr)
        return 1
    print("RecipeBook HTTPS health endpoint verified. Actual extraction must still pass the live Android-client test.")
    return 0


if __name__ == "__main__": raise SystemExit(main())
