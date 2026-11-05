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
import java.net.URL
import java.net.SocketTimeoutException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException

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
@Serializable data class SourceContent(val text: String, val title: String = "", val author: String = "", val imageUrl: String = "", val provenance: String = "Official API source text")
@Serializable private data class ServiceError(val error: String = "provider_unavailable")

interface SourceContentService { suspend fun fetch(link: RecipeLink, session: BackendSession): SourceContent }

class HttpsSourceContentService(
    private val openConnection: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) : SourceContentService {
    private val json = Json { ignoreUnknownKeys = true }
    override suspend fun fetch(link: RecipeLink, session: BackendSession): SourceContent = withContext(Dispatchers.IO) {
        if (!session.isConfigured()) throw AutomaticImportException(ImportProblems.from("service_not_configured"))
        val connection = openConnection(URI(session.baseUrl.trimEnd('/') + "/v1/extract").toURL())
        try {
            connection.instanceFollowRedirects = false // Never forward authorization across redirects.
            connection.connectTimeout = 10_000
            connection.readTimeout = 120_000
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            connection.setRequestProperty("Content-Type", "application/json")
            val request = json.encodeToString(ExtractRequest(link.url)).toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(request.size)
            connection.outputStream.use { it.write(request) }
            val code = connection.responseCode
            if (code != 200) {
                val fallback = when (code) {
                    401, 403 -> "service_access_denied"
                    429 -> "rate_limited"
                    503 -> "provider_unavailable"
                    422 -> "provider_unavailable"
                    else -> "provider_unavailable"
                }
                val serviceCode = try {
                    connection.errorStream?.use { stream ->
                        val data = ByteArray(8193)
                        var count = 0
                        while (count < data.size) {
                            val n = stream.read(data, count, data.size - count)
                            if (n < 0) break
                            count += n
                        }
                        if (count > 8192) fallback else json.decodeFromString<ServiceError>(data.copyOf(count).toString(Charsets.UTF_8)).error
                    } ?: fallback
                } catch (_: Exception) { fallback }
                throw AutomaticImportException(ImportProblems.from(serviceCode))
            }
            val bytes = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(4096)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (bytes.size() + read > 200_000) throw AutomaticImportException(ImportProblems.from("provider_response_too_large"))
                    bytes.write(buffer, 0, read)
                }
            }
            json.decodeFromString<SourceContent>(bytes.toString("UTF-8"))
        } catch (e: CancellationException) { throw e }
        catch (e: AutomaticImportException) { throw e }
        catch (_: SocketTimeoutException) { throw AutomaticImportException(ImportProblems.from("timeout")) }
        catch (_: IOException) { throw AutomaticImportException(ImportProblems.from("network_unavailable")) }
        catch (_: SerializationException) { throw AutomaticImportException(ImportProblems.from("invalid_service_response")) }
        finally { connection.disconnect() }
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
        if (source.text.isBlank()) throw AutomaticImportException(ImportProblems.from("no_recipe_text_available"))
        return try {
            val method = when (source.provenance) {
                "Official YouTube description + authorized captions" -> source.provenance
                "Official YouTube authorized captions" -> source.provenance
                "Website structured recipe metadata" -> source.provenance
                else -> "Official API source text"
            }
            RecipeTextParser().parse(source.text, link, source.title, source.author, source.imageUrl, method)
        } catch (e: AutomaticImportException) { throw e }
        catch (_: IllegalArgumentException) { throw AutomaticImportException(ImportProblems.from("invalid_service_response")) }
    }
}
class InstagramExtractor(service: SourceContentService) : OfficialPlatformExtractor(RecipePlatform.INSTAGRAM, service)
class YouTubeExtractor(service: SourceContentService) : OfficialPlatformExtractor(RecipePlatform.YOUTUBE, service)
class PinterestExtractor(service: SourceContentService) : OfficialPlatformExtractor(RecipePlatform.PINTEREST, service)

class WebsiteExtractor(service: SourceContentService) : OfficialPlatformExtractor(RecipePlatform.WEBSITE, service)

class RecipeImportCoordinator(service: SourceContentService = HttpsSourceContentService()) {
    private val extractors = listOf(InstagramExtractor(service), YouTubeExtractor(service), PinterestExtractor(service), WebsiteExtractor(service)).associateBy { it.platform }
    suspend fun extract(link: RecipeLink, session: BackendSession): RecipeDraft {
        if (!session.isConfigured()) {
            val code = if (session.accessToken.isBlank() && BackendSession(session.baseUrl, "validation-only").isConfigured()) "service_auth_required" else "service_not_configured"
            throw AutomaticImportException(ImportProblems.from(code))
        }
        return extractors.getValue(link.platform).extract(link, session)
    }
}
