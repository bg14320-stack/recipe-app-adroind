package com.recipebook.data.extraction

/** Stable service codes, mapped locally. Never display untrusted upstream error text. */
data class ImportProblem(val code: String, val explanation: String, val remedy: String)
class AutomaticImportException(val problem: ImportProblem) : IllegalArgumentException(problem.explanation)

object ImportProblems {
    fun from(code: String): ImportProblem = when (code) {
        "service_not_configured" -> ImportProblem(code, "Automatic import has no configured service connection.", "Connect a deployed HTTPS service in Import connection, or use pasted source text as a fallback.")
        "unauthorized", "service_access_denied" -> ImportProblem(code, "The import service rejected its access token.", "Update the service connection token. No platform login credentials belong in the app.")
        "platform_not_configured", "invalid_instagram_configuration" -> ImportProblem(code, "The service is missing this platform's API credentials or configuration.", "The service operator must configure approved platform access. Paste source text for now.")
        "media_not_in_authorized_account" -> ImportProblem(code, "Instagram did not expose this post in the connected professional account's accessible media.", "Other creators' or private posts cannot be read through this account. Paste a permitted caption instead.")
        "paste_full_pin_url_or_text" -> ImportProblem(code, "The Pinterest short link cannot be resolved through the supported API path.", "Use the full pinterest.com/pin/numeric-id URL. No short-link scraping or redirects are attempted.")
        "provider_access_unavailable" -> ImportProblem(code, "The platform denied access to this content or the configured permission is insufficient.", "Check account permissions and content availability, or paste source text you may use.")
        "video_unavailable" -> ImportProblem(code, "YouTube did not return this video through the official API.", "Check the video URL and availability. Private or removed videos may be inaccessible.")
        "no_recipe_text_available" -> ImportProblem(code, "The accessible source has no usable caption, description or authorized transcript.", "RecipeBook does not analyze or invent a recipe from a video. Paste permitted recipe text if you have it.")
        "incomplete_recipe" -> ImportProblem(code, "The accessible source does not contain a complete identifiable recipe.", "Missing ingredients or instructions were not invented. Review partial details or paste more source text.")
        "rate_limited", "provider_quota_exceeded" -> ImportProblem(code, "The service or platform quota has been reached.", "Retry later, or use the source-text fallback.")
        "unsupported_video_url", "unsupported_instagram_url", "unsupported_url", "invalid_url" -> ImportProblem(code, "This is not a supported post, video or Pin URL.", "Use a complete HTTPS post/video/Pin link from Instagram, YouTube or Pinterest.")
        "provider_redirect_not_allowed" -> ImportProblem(code, "The platform redirected a request outside the supported API flow.", "No authorization headers were forwarded. Paste permitted source text instead.")
        "timeout" -> ImportProblem(code, "The automatic import request timed out.", "Check the connection and retry. Pasted-text fallback remains available.")
        "network_unavailable" -> ImportProblem(code, "The import service could not be reached securely.", "Check its HTTPS address, certificate and Internet connection, or use pasted text.")
        "invalid_service_response", "provider_response_too_large", "source_text_too_large", "invalid_provider_response" -> ImportProblem(code, "The service returned unusable or oversized source data.", "No recipe was extracted. Retry after the service is fixed or use pasted text.")
        else -> ImportProblem("provider_unavailable", "Automatic content access is unavailable for this request.", "The platform/service may be unavailable. Retry later or paste source text you may use.")
    }
}
