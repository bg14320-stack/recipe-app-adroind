package com.recipebook.data.extraction

import com.recipebook.data.RecipeLink
import com.recipebook.data.RecipePlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI

/** These are service session credentials, not social-platform API credentials. Never persisted. */
data class BackendSession(val baseUrl: String = "", val accessToken: String = "") {
    fun isConfigured(): Boolean = try {
        val u = URI(baseUrl)
        baseUrl.length <= 2048 && u.scheme == "https" && !u.host.isNullOrBlank() && u.rawUserInfo == null &&
            u.query == null && u.fragment == null && accessToken.isNotBlank() &&
            accessToken.length <= 4096 && accessToken.all { it.code in 33..126 }
    } catch (_: Exception) { false }
}

@Serializable private data class ExtractRequest(val url: String)
@Serializable data class SourceContent(val text: String, val title: String = "", val author: String = "", val imageUrl: String = "")

interface SourceContentService { suspend fun fetch(link: RecipeLink, session: BackendSession): SourceContent }

class HttpsSourceContentService : SourceContentService {
    private val json = Json { ignoreUnknownKeys = true }
    override suspend fun fetch(link: RecipeLink, session: BackendSession): SourceContent = withContext(Dispatchers.IO) {
        require(session.isConfigured()) { "Configure an HTTPS service URL and access token, or paste source text below." }
        val connection = URI(session.baseUrl.trimEnd('/') + "/v1/extract").toURL().openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false // Never forward authorization across redirects.
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(json.encodeToString(ExtractRequest(link.url)).toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code != 200) throw IllegalStateException(when (code) {
                401, 403 -> "The service rejected access. Check your session token or paste the source text."
                422 -> "This link cannot be read by the official API. Paste its caption or recipe text."
                429 -> "The service or platform quota is reached. Try later or paste source text."
                503 -> "The platform adapter needs server-side credentials. Paste source text for now."
                else -> "Automatic access is unavailable. Paste source text to continue."
            })
            val bytes = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(4096)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    require(bytes.size() + read <= 200_000) { "The service response is too large. Use manual text import." }
                    bytes.write(buffer, 0, read)
                }
            }
            json.decodeFromString<SourceContent>(bytes.toString("UTF-8"))
        } finally { connection.disconnect() }
    }
}

interface PlatformExtractor {
    val platform: RecipePlatform
    suspend fun extract(link: RecipeLink, session: BackendSession): RecipeDraft
}

abstract class OfficialPlatformExtractor(
    final override val platform: RecipePlatform,
    private val service: SourceContentService,
) : PlatformExtractor {
    override suspend fun extract(link: RecipeLink, session: BackendSession): RecipeDraft {
        require(link.platform == platform) { "The link does not match this platform adapter." }
        val source = service.fetch(link, session)
        return RecipeTextParser().parse(source.text, link, source.title, source.author, source.imageUrl, "Official API source text")
    }
}
class InstagramExtractor(service: SourceContentService) : OfficialPlatformExtractor(RecipePlatform.INSTAGRAM, service)
class YouTubeExtractor(service: SourceContentService) : OfficialPlatformExtractor(RecipePlatform.YOUTUBE, service)
class PinterestExtractor(service: SourceContentService) : OfficialPlatformExtractor(RecipePlatform.PINTEREST, service)

class RecipeImportCoordinator(service: SourceContentService = HttpsSourceContentService()) {
    private val extractors = listOf(InstagramExtractor(service), YouTubeExtractor(service), PinterestExtractor(service)).associateBy { it.platform }
    suspend fun extract(link: RecipeLink, session: BackendSession): RecipeDraft {
        require(session.isConfigured()) { "Automatic import needs an optional HTTPS service. Paste source text below to import now." }
        return extractors.getValue(link.platform).extract(link, session)
    }
}
