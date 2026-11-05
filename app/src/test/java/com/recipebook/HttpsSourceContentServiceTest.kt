package com.recipebook

import com.recipebook.data.*
import com.recipebook.data.extraction.*
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.*
import org.junit.Assert.*
import java.net.Proxy
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

/** Real loopback HTTPS with a trusted test CA; no disabled certificate/hostname verification. */
class HttpsSourceContentServiceTest {
    private lateinit var server: MockWebServer
    private lateinit var service: HttpsSourceContentService
    private lateinit var session: BackendSession
    private val link = RecipeLink("https://youtu.be/abcdefghijk", RecipePlatform.YOUTUBE)
    @Before fun setup() {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        server = MockWebServer().apply { useHttps(serverTls.sslSocketFactory(), false); start() }
        session = BackendSession(server.url("/").toString().trimEnd('/'), "runtime-service-session")
        service = HttpsSourceContentService { url ->
            // Loopback-only fixture traffic is independent of the cloud's outbound proxy.
            (url.openConnection(Proxy.NO_PROXY) as HttpsURLConnection).apply { sslSocketFactory = clientTls.sslSocketFactory() }
        }
    }
    @After fun teardown() { server.shutdown() }

    @Test fun `HTTPS request authenticates and yields source-backed recipe`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"text":"Ingredients:\n2 eggs\nInstructions:\nCook.","title":"Egg","author":"Chef"}"""))
        val draft = RecipeImportCoordinator(service).extract(link, session)
        assertEquals(listOf("2 eggs"), draft.ingredients)
        assertTrue(draft.validationErrors().isEmpty())
        val request = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("POST", request.method)
        assertEquals("/v1/extract", request.path)
        assertEquals("Bearer runtime-service-session", request.getHeader("Authorization"))
        assertEquals("""{"url":"https://youtu.be/abcdefghijk"}""", request.body.readUtf8())
    }

    @Test fun `structured restriction code is preserved and upstream text is never displayed`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(422).setBody("""{"error":"media_not_in_authorized_account","message":"UNTRUSTED DETAILS"}"""))
        try { service.fetch(link, session); fail("Expected failure") }
        catch (e: AutomaticImportException) {
            assertEquals("media_not_in_authorized_account", e.problem.code)
            assertFalse(e.message!!.contains("UNTRUSTED"))
        }
    }

    @Test fun `redirect is refused without forwarding service token`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/redirect-target")))
        try { service.fetch(link, session); fail("Expected failure") } catch (_: AutomaticImportException) { }
        assertEquals(1, server.requestCount)
        assertEquals("/v1/extract", server.takeRequest().path)
    }

    @Test fun `malformed service JSON never creates a recipe`() = runBlocking {
        server.enqueue(MockResponse().setBody("not json"))
        try { service.fetch(link, session); fail("Expected malformed response error") }
        catch (e: AutomaticImportException) { assertEquals("invalid_service_response", e.problem.code) }
    }

    @Test fun `oversized source response is rejected`() = runBlocking {
        server.enqueue(MockResponse().setBody("x".repeat(200001)))
        try { service.fetch(link, session); fail("Expected size error") }
        catch (e: AutomaticImportException) { assertEquals("provider_response_too_large", e.problem.code) }
    }

    @Test fun `quota failure has actionable reason`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":"provider_quota_exceeded"}"""))
        try { service.fetch(link, session); fail("Expected quota failure") }
        catch (e: AutomaticImportException) { assertEquals("provider_quota_exceeded", e.problem.code) }
    }

    @Test fun `unknown service outage is not falsely diagnosed as missing platform credentials`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503).setBody("<html>upstream unavailable</html>"))
        try { service.fetch(link, session); fail("Expected outage") }
        catch (e: AutomaticImportException) { assertEquals("provider_unavailable", e.problem.code) }
    }

    @Test fun `blank caption is not treated as complete automatic extraction`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"text":"","title":"Just metadata"}"""))
        try { RecipeImportCoordinator(service).extract(link, session); fail("Expected missing source text") }
        catch (e: AutomaticImportException) { assertEquals("no_recipe_text_available", e.problem.code) }
    }
}
