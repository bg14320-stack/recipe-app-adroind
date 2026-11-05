package com.recipebook.data

import java.net.URI
import java.net.URISyntaxException
import java.util.Locale
import java.net.URLDecoder

/** Exact host allowlist: suffix checks would admit deceptive subdomains. */
class RecipeLinkValidator {
    private val hosts = mapOf(
        "instagram.com" to RecipePlatform.INSTAGRAM,
        "www.instagram.com" to RecipePlatform.INSTAGRAM,
        "youtube.com" to RecipePlatform.YOUTUBE,
        "www.youtube.com" to RecipePlatform.YOUTUBE,
        "m.youtube.com" to RecipePlatform.YOUTUBE,
        "youtu.be" to RecipePlatform.YOUTUBE,
        "pinterest.com" to RecipePlatform.PINTEREST,
        "www.pinterest.com" to RecipePlatform.PINTEREST,
        "pin.it" to RecipePlatform.PINTEREST,
    )

    fun validate(input: String): LinkValidation {
        val text = input.trim()
        if (text.isEmpty()) return invalid("Paste or share a recipe link first.")
        if (text.length > MAX_LENGTH) return invalid("This link is too long. Use a single link under 4,096 characters.")
        if (text.any { it.isWhitespace() || it.isISOControl() } || '\\' in text) {
            return invalid("Enter one complete URL without spaces or extra text.")
        }
        val uri = try { URI(text) } catch (_: URISyntaxException) {
            return invalid("This link is malformed. Copy the complete HTTPS link and try again.")
        }
        if (!uri.scheme.equals("https", ignoreCase = true)) {
            return invalid("Use a secure link beginning with https://.")
        }
        if (uri.rawUserInfo != null || uri.port != -1) {
            return invalid("Links with sign-in details or custom ports are not supported.")
        }
        val host = uri.host?.lowercase(Locale.ROOT)
            ?: return invalid("This link has an invalid hostname.")
        val platform = hosts[host] ?: run {
            val suspicious = listOf("instagram", "youtube", "pinterest", "youtu", "pin.it").any(host::contains)
            val unsupported = host == "tiktok.com" || host.endsWith(".tiktok.com") || host == "facebook.com" || host.endsWith(".facebook.com")
            val publicHostname = host.matches(Regex("[a-z0-9-]+(?:\\.[a-z0-9-]+)+")) &&
                !host.all { it.isDigit() || it == '.' } && !host.split('.').any { it.startsWith("xn--") } &&
                !listOf(".local", ".internal", ".localhost", ".test", ".invalid").any(host::endsWith)
            if (suspicious || unsupported || !publicHostname) return invalid("This hostname is unsupported or resembles a deceptive social link.")
            RecipePlatform.WEBSITE // Eligibility, DNS/IP safety, robots and Recipe metadata are checked by the service.
        }
        // A trailing colon is an empty port, which java.net.URI represents as -1.
        if (!uri.rawAuthority.equals(host, ignoreCase = true)) {
            return invalid("This link has an invalid hostname or port.")
        }
        if (uri.rawPath.isNullOrEmpty() || uri.rawPath == "/") {
            return invalid("Share a specific post, video, or pin instead of a platform homepage.")
        }
        // Strip tracking query parameters except YouTube's video identifier.
        val query = if (platform == RecipePlatform.YOUTUBE && uri.path == "/watch") {
            uri.rawQuery?.split('&')?.firstOrNull { it.startsWith("v=") && it.length > 2 }
                ?: return invalid("This YouTube link is missing its video ID.")
        } else if (platform == RecipePlatform.WEBSITE) {
            uri.rawQuery?.split('&')?.filterNot {
                val name = URLDecoder.decode(it.substringBefore('='), "UTF-8").lowercase(Locale.ROOT)
                name.startsWith("utm_") || name in setOf("fbclid", "gclid", "igshid")
            }?.joinToString("&")?.takeIf(String::isNotBlank)
        } else null
        val cleanUrl = "https://$host${uri.rawPath}" + (query?.let { "?$it" } ?: "")
        return LinkValidation.Valid(RecipeLink(cleanUrl, platform))
    }

    private fun invalid(message: String) = LinkValidation.Invalid(message)

    companion object { const val MAX_LENGTH = 4096 }
}
