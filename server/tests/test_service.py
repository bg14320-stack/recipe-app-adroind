import json
import os
import threading
import unittest
from http.server import ThreadingHTTPServer
from unittest.mock import patch
from urllib.request import Request, urlopen
from urllib.error import HTTPError

from server import recipebook_service as s


class ProviderTests(unittest.TestCase):
    def test_rejects_deceptive_or_unsafe_urls(self):
        for url in ["https://youtube.com.evil.test/watch?v=abc", "https://evil@youtube.com/watch?v=abc", "http://youtube.com/watch?v=abc", "https://instagram.com:/p/a", "https://instagram.com\\@evil.test/p/a", "https://%79outube.com/watch?v=abc", "", "https://youtube.com"]:
            with self.subTest(url=url), self.assertRaises(s.ImportFailure): s.identify(url)

    @patch.dict(os.environ, {"YOUTUBE_API_KEY": "test-only"}, clear=True)
    @patch.object(s, "read_json")
    def test_youtube_reads_official_description_not_transcript(self, read):
        read.return_value = {"items": [{"snippet": {"title": "Soup", "description": "Ingredients:\n2 carrots\nInstructions:\nBoil.", "channelTitle": "Cook"}}]}
        result = s.extract("https://youtube.com/shorts/abcdefghijk")
        self.assertEqual("Soup", result["title"])
        self.assertIn("2 carrots", result["text"])
        self.assertTrue(read.call_args.args[0].startswith("https://www.googleapis.com/youtube/v3/videos?"))
        self.assertEqual("", result["imageUrl"])

    @patch.dict(os.environ, {}, clear=True)
    def test_missing_youtube_configuration(self):
        with self.assertRaises(s.ImportFailure) as result: s.extract("https://youtu.be/abcdefghijk")
        self.assertEqual(503, result.exception.status)

    def test_pinterest_short_link_is_not_resolved(self):
        with patch.object(s, "read_json") as read, self.assertRaises(s.ImportFailure):
            s.extract("https://pin.it/abc")
        read.assert_not_called()

    @patch.dict(os.environ, {"PINTEREST_ACCESS_TOKEN": "test-only"}, clear=True)
    @patch.object(s, "read_json", return_value={"description": "Ingredients:\n1 egg\nMethod:\nCook.", "title": "Egg", "board_owner": {"username": "chef"}})
    def test_pinterest_uses_fixed_official_host(self, read):
        result = s.extract("https://pinterest.com/pin/12345/")
        self.assertEqual("chef", result["author"])
        self.assertEqual("https://api.pinterest.com/v5/pins/12345", read.call_args.args[0])

    @patch.dict(os.environ, {"INSTAGRAM_ACCESS_TOKEN": "test-only", "INSTAGRAM_USER_ID": "123", "INSTAGRAM_GRAPH_VERSION": "v24.0"}, clear=True)
    @patch.object(s, "read_json")
    def test_instagram_only_finds_authorized_media(self, read):
        read.return_value = {"data": [{"permalink": "https://www.instagram.com/reel/abc/", "caption": "Ingredients:\n1 egg\nSteps:\nCook.", "username": "chef"}]}
        self.assertEqual("chef", s.extract("https://instagram.com/reel/abc/")["author"])
        self.assertTrue(read.call_args.args[0].startswith("https://graph.instagram.com/v24.0/123/media?"))
        with self.assertRaises(s.ImportFailure): s.extract("https://instagram.com/reel/other/")

    def test_images_need_explicit_server_permission(self):
        with patch.dict(os.environ, {}, clear=True): self.assertEqual("", s.content("text", image="https://image.example/a.jpg")["imageUrl"])
        with patch.dict(os.environ, {"RECIPEBOOK_ALLOW_IMAGES": "true"}, clear=True): self.assertEqual("https://image.example/a.jpg", s.content("text", image="https://image.example/a.jpg")["imageUrl"])

    def test_redirects_never_forward_credentials(self):
        with self.assertRaises(s.ImportFailure): s.NoRedirects().redirect_request(None, None, 302, "", {}, "https://evil.test")

    def test_null_metadata_is_not_invented(self):
        self.assertEqual("", s.content("text", title=None, author=None)["title"])
        self.assertEqual("", s.content("text", title=None, author=None)["author"])

    def test_blank_content_is_not_a_recipe(self):
        with self.assertRaises(s.ImportFailure): s.content(" ")


class CaptionTests(unittest.TestCase):
    def test_webvtt_keeps_spoken_numbers_and_drops_only_cue_metadata(self):
        vtt = "WEBVTT\n\n17\n00:00:01.000 --> 00:00:03.000\nIngredients:\n2\neggs\n\n18\n00:00:03.000 --> 00:00:06.000\nInstructions:\n<v Cook>Beat &amp; cook.</v>\n"
        self.assertEqual("Ingredients:\n2\neggs\nInstructions:\nBeat & cook.", s.caption_text(vtt))

    @patch.dict(os.environ, {"YOUTUBE_OAUTH_ACCESS_TOKEN": "owner-oauth-fixture"}, clear=True)
    @patch.object(s, "read_text", return_value="WEBVTT\n\n00:00:01.000 --> 00:00:04.000\nIngredients:\n2 eggs\nInstructions:\nCook.\n")
    @patch.object(s, "read_json")
    def test_owner_authorized_caption_download_is_a_real_adapter_path(self, read_json, read_text):
        read_json.side_effect = [
            {"items": [{"snippet": {"title": "Eggs", "description": "", "channelTitle": "Owner"}}]},
            {"items": [{"id": "owner-track", "snippet": {"language": "en", "isDraft": False}}]},
        ]
        result = s.extract("https://youtube.com/watch?v=abcdefghijk")
        self.assertIn("2 eggs", result["text"])
        self.assertEqual("Official YouTube authorized captions", result["provenance"])
        self.assertEqual("https://www.googleapis.com/youtube/v3/captions/owner-track?tfmt=vtt", read_text.call_args.args[0])
        self.assertEqual({"Authorization": "Bearer owner-oauth-fixture"}, read_text.call_args.args[1])

    @patch.dict(os.environ, {"YOUTUBE_API_KEY": "key-fixture"}, clear=True)
    @patch.object(s, "authorized_youtube_captions")
    @patch.object(s, "read_json", return_value={"items": [{"snippet": {"description": "Ingredients:\n2 eggs\nInstructions:\nCook."}}]})
    def test_api_key_does_not_grant_arbitrary_transcript_access(self, read_json, captions):
        s.extract("https://youtu.be/abcdefghijk")
        captions.assert_not_called()

    @patch.dict(os.environ, {"YOUTUBE_OAUTH_ACCESS_TOKEN": "owner-oauth-fixture"}, clear=True)
    @patch.object(s, "authorized_youtube_captions", side_effect=s.ImportFailure(422, "provider_access_unavailable"))
    @patch.object(s, "read_json", return_value={"items": [{"snippet": {"description": "Ingredients:\n2 eggs\nInstructions:\nCook."}}]})
    def test_denied_captions_preserve_accessible_description(self, read_json, captions):
        result = s.extract("https://youtu.be/abcdefghijk")
        self.assertIn("2 eggs", result["text"])
        self.assertEqual("Official API source text", result["provenance"])

    @patch.dict(os.environ, {"YOUTUBE_OAUTH_ACCESS_TOKEN": "owner-oauth-fixture"}, clear=True)
    @patch.object(s, "authorized_youtube_captions", side_effect=s.ImportFailure(422, "provider_access_unavailable"))
    @patch.object(s, "read_json", return_value={"items": [{"snippet": {"description": ""}}]})
    def test_no_description_and_denied_caption_access_fails_clearly(self, read_json, captions):
        with self.assertRaises(s.ImportFailure) as result:
            s.extract("https://youtu.be/abcdefghijk")
        self.assertEqual("provider_access_unavailable", result.exception.code)

    @patch.object(s, "build_opener")
    def test_quota_errors_are_mapped_without_leaking_provider_message(self, opener):
        from urllib.error import HTTPError
        from io import BytesIO
        error = HTTPError("https://www.googleapis.com/youtube/v3/videos", 403, "private upstream details", {},
                          BytesIO(b'{"error":{"errors":[{"reason":"quotaExceeded"}]}}'))
        opener.return_value.open.side_effect = error
        with self.assertRaises(s.ImportFailure) as result: s.read_json("https://www.googleapis.com/youtube/v3/videos")
        self.assertEqual(429, result.exception.status)
        self.assertEqual("provider_quota_exceeded", result.exception.code)


class HttpTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.server = ThreadingHTTPServer(("127.0.0.1", 0), s.Handler)
        cls.thread = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()
        cls.base = "http://127.0.0.1:" + str(cls.server.server_port)

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown(); cls.server.server_close(); cls.thread.join()

    def request(self, payload, token="test-session", path="/v1/extract"):
        req = Request(self.base + path, data=json.dumps(payload).encode(), headers={"Authorization": "Bearer " + token, "Content-Type": "application/json"})
        try:
            with urlopen(req, timeout=5) as response: return response.status, json.load(response)
        except HTTPError as error: return error.code, json.load(error)

    @patch.dict(os.environ, {"RECIPEBOOK_SERVICE_TOKEN": "test-session"}, clear=True)
    def test_authentication_required(self):
        status, _ = self.request({"url": "https://youtu.be/abcdefghijk"}, token="wrong")
        self.assertEqual(401, status)

    @patch.dict(os.environ, {"RECIPEBOOK_SERVICE_TOKEN": "test-session"}, clear=True)
    def test_real_http_reports_unconfigured_provider(self):
        status, result = self.request({"url": "https://youtu.be/abcdefghijk"})
        self.assertEqual(503, status)
        self.assertEqual({"error": "platform_not_configured"}, result)

    @patch.dict(os.environ, {"RECIPEBOOK_SERVICE_TOKEN": "test-session", "YOUTUBE_API_KEY": "test-only"}, clear=True)
    @patch.object(s, "read_json", return_value={"items": [{"snippet": {"description": "Ingredients:\n2 eggs\nInstructions:\nCook."}}]})
    def test_http_contract_with_mocked_official_provider(self, read):
        status, result = self.request({"url": "https://youtu.be/abcdefghijk"})
        self.assertEqual(200, status)
        self.assertIn("2 eggs", result["text"])
        self.assertNotIn("token", result)

    @patch.dict(os.environ, {"RECIPEBOOK_SERVICE_TOKEN": "test-session"}, clear=True)
    def test_url_validation_applies_at_server_boundary(self):
        status, _ = self.request({"url": "https://youtube.com.evil.test/watch?v=abc"})
        self.assertEqual(422, status)


if __name__ == "__main__": unittest.main()
