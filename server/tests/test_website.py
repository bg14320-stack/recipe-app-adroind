import io
import json
import os
import socket
import unittest
from unittest.mock import patch, MagicMock
from server import website as w
from server import wsgi

HTML = '''<html><script type="application/ld+json">{"@graph":[{"@type":"Recipe","name":"My rice","recipeIngredient":["1½ cups rice","2 cups water"],"recipeInstructions":[{"@type":"HowToStep","text":"Simmer until cooked."}],"recipeYield":"2 servings","image":"https://images.example/a.jpg"}]}</script></html>'''


class WebsiteTests(unittest.TestCase):
    def setUp(self): w._last_fetch.clear()

    def test_schema_metadata_preserves_quantities_units_and_servings(self):
        result = json.loads(w.recipe_from_html(HTML))
        self.assertEqual(["1½ cups rice", "2 cups water"], result["recipeIngredient"])
        self.assertEqual("2 servings", result["recipeYield"])
        self.assertNotIn("image", result)
        self.assertIn("image", json.loads(w.recipe_from_html(HTML, allow_images=True)))

    def test_explicit_paywall_is_not_used_even_when_recipe_metadata_is_present(self):
        source = HTML.replace('"@type":"Recipe"', '"@type":"Recipe","isAccessibleForFree":false')
        with self.assertRaises(w.WebsiteFailure) as result: w.recipe_from_html(source)
        self.assertEqual("website_access_denied", result.exception.code)

    def test_metadata_markup_and_entities_are_cleaned_without_inventing_amounts(self):
        source = HTML.replace("1½ cups rice", "1&amp;frac12; cups rice").replace("Simmer until cooked.", "&lt;p&gt;Simmer &amp;amp; stir.&lt;/p&gt;")
        # JSON-LD encodes markup as actual JSON string characters, not an HTML attribute.
        source = source.replace("1&amp;frac12;", "1&frac12;").replace("&lt;p&gt;", "<p>").replace("&lt;/p&gt;", "</p>").replace("&amp;amp;", "&amp;")
        result = json.loads(w.recipe_from_html(source))
        self.assertEqual("1½ cups rice", result["recipeIngredient"][0])
        self.assertEqual("Simmer & stir.", result["recipeInstructions"][0]["text"])

    def test_no_metadata_never_fabricates_recipe(self):
        with self.assertRaises(w.WebsiteFailure) as result: w.recipe_from_html("<html>Watch this video</html>")
        self.assertEqual("website_no_recipe_metadata", result.exception.code)

    @patch.dict(os.environ, {}, clear=True)
    @patch.object(w, "public_addresses")
    def test_unknown_publisher_is_never_contacted(self, dns):
        with self.assertRaises(w.WebsiteFailure): w.extract_website("https://publisher.example/recipe")
        dns.assert_not_called()

    @patch.object(socket, "getaddrinfo", return_value=[(2, 1, 6, "", ("127.0.0.1", 443))])
    def test_private_dns_answer_is_rejected(self, dns):
        with self.assertRaises(w.WebsiteFailure) as result: w.public_addresses("publisher.example")
        self.assertEqual("website_private_address", result.exception.code)

    @patch.object(socket, "getaddrinfo", return_value=[(2, 1, 6, "", ("1.1.1.1", 443)), (2, 1, 6, "", ("169.254.169.254", 443))])
    def test_mixed_public_metadata_address_is_rejected(self, dns):
        with self.assertRaises(w.WebsiteFailure): w.public_addresses("publisher.example")

    @patch.dict(os.environ, {"RECIPEBOOK_WEBSITE_HOSTS": "publisher.example"}, clear=True)
    @patch.object(w, "public_addresses", return_value=["1.1.1.1"])
    @patch.object(w, "fetch_page")
    def test_robots_denial_stops_before_recipe_page(self, fetch, dns):
        fetch.return_value = (200, "text/plain", "User-agent: *\nDisallow: /\n")
        with self.assertRaises(w.WebsiteFailure) as result: w.extract_website("https://publisher.example/recipe")
        self.assertEqual("website_robots_denied", result.exception.code)
        self.assertEqual(1, fetch.call_count)

    @patch.dict(os.environ, {"RECIPEBOOK_WEBSITE_HOSTS": "publisher.example"}, clear=True)
    @patch.object(w, "public_addresses", return_value=["1.1.1.1"])
    @patch.object(w, "fetch_page")
    def test_approved_page_uses_same_vetted_ip_for_robots_and_metadata(self, fetch, dns):
        fetch.side_effect = [(200, "text/plain", "User-agent: *\nAllow: /\n"), (200, "text/html; charset=utf-8", HTML)]
        result = w.extract_website("https://publisher.example/recipe?p=2")
        self.assertEqual("My rice", json.loads(result["text"])["name"])
        self.assertEqual("/recipe?p=2", fetch.call_args.args[1])
        self.assertEqual(["1.1.1.1"], fetch.call_args.args[2])

    @patch.dict(os.environ, {"RECIPEBOOK_WEBSITE_HOSTS": "publisher.example"}, clear=True)
    @patch.object(w, "public_addresses", return_value=["1.1.1.1"])
    @patch.object(w, "fetch_page", side_effect=[(404, "text/plain", ""), (302, "text/html", "")])
    def test_redirect_never_fetches_destination(self, fetch, dns):
        with self.assertRaises(w.WebsiteFailure) as result: w.extract_website("https://publisher.example/recipe")
        self.assertEqual("website_redirect_not_followed", result.exception.code)
        self.assertEqual(2, fetch.call_count)

    @patch.dict(os.environ, {"HTTPS_PROXY": "http://proxy:8080"}, clear=True)
    @patch.object(w, "PinnedConnection")
    def test_existing_proxy_is_never_bypassed(self, connection):
        with self.assertRaises(w.WebsiteFailure) as result: w.fetch_page("publisher.example", "/", ["1.1.1.1"], 1000)
        self.assertEqual("website_egress_not_configured", result.exception.code)
        connection.assert_not_called()

    @patch.dict(os.environ, {"RECIPEBOOK_WEBSITE_HOSTS": "publisher.example"}, clear=True)
    @patch.object(w, "public_addresses", return_value=["1.1.1.1"])
    @patch.object(w, "fetch_page", return_value=(503, "text/plain", ""))
    def test_unavailable_robots_fails_closed(self, fetch, dns):
        with self.assertRaises(w.WebsiteFailure) as result: w.extract_website("https://publisher.example/recipe")
        self.assertEqual("website_robots_unavailable", result.exception.code)

    def test_deep_or_invalid_metadata_is_not_a_success(self):
        for source in ['<script type="application/ld+json">invalid</script>', '<script type="application/ld+json">' + '[' * 50 + '{}' + ']' * 50 + '</script>']:
            with self.assertRaises(w.WebsiteFailure): w.recipe_from_html(source)


class WsgiTests(unittest.TestCase):
    def setUp(self): wsgi._times.clear()
    def call(self, path="/v1/extract", method="POST", token="x" * 40, payload=None):
        body = json.dumps(payload or {"url": "https://publisher.example/recipe"}).encode()
        environ = {"PATH_INFO": path, "REQUEST_METHOD": method, "HTTP_AUTHORIZATION": "Bearer " + token, "CONTENT_TYPE": "application/json", "CONTENT_LENGTH": str(len(body)), "wsgi.input": io.BytesIO(body)}
        status = []
        result = wsgi.application(environ, lambda code, headers: status.append((code, headers)))
        return int(status[0][0].split()[0]), json.loads(b"".join(result))

    def test_health_identifies_service_but_does_not_claim_provider_access(self):
        status, result = self.call("/health", "GET")
        self.assertEqual(200, status)
        self.assertEqual("recipebook", result["service"])
        self.assertNotIn("platformsReady", result)

    @patch.dict(os.environ, {"RECIPEBOOK_SERVICE_TOKEN": "x" * 40}, clear=True)
    @patch.object(wsgi, "extract")
    def test_bad_auth_never_calls_provider(self, extract):
        self.assertEqual(401, self.call(token="wrong")[0])
        extract.assert_not_called()

    @patch.dict(os.environ, {"RECIPEBOOK_SERVICE_TOKEN": "x" * 40}, clear=True)
    def test_real_production_route_reports_disabled_website(self):
        self.assertEqual((422, {"error": "website_not_enabled"}), self.call())

    @patch.dict(os.environ, {"RECIPEBOOK_SERVICE_TOKEN": "x" * 40}, clear=True)
    @patch.object(wsgi, "extract", return_value={"text": "source text"})
    def test_authenticated_wsgi_contract(self, extract):
        self.assertEqual((200, {"text": "source text"}), self.call())

    @patch.dict(os.environ, {}, clear=True)
    def test_missing_server_secret_is_explicit(self):
        self.assertEqual((503, {"error": "service_not_configured"}), self.call())

if __name__ == "__main__": unittest.main()
