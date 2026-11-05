package com.recipebook.data.extraction

/** Stable service codes, mapped locally. Never display untrusted upstream error text. */
data class ImportProblem(val code: String, val explanation: String, val remedy: String)
class AutomaticImportException(val problem: ImportProblem) : IllegalArgumentException(problem.explanation)

object ImportProblems {
    fun from(code: String): ImportProblem = when (code) {
        "website_not_enabled" -> ImportProblem(code, "This recipe website is not enabled by the service operator.", "The operator must approve the exact publisher hostname after checking permitted use. Other websites are not fetched.")
        "website_robots_denied", "website_robots_unavailable" -> ImportProblem(code, "The website's crawl rules deny access or could not be checked.", "RecipeBook will not bypass those rules. Use permitted source text as fallback.")
        "website_private_address" -> ImportProblem(code, "The website resolves to a private or reserved network address.", "Only approved public HTTPS recipe publishers can be fetched.")
        "website_egress_not_configured" -> ImportProblem(code, "The service's network route cannot safely fetch recipe websites.", "The operator must provide a public-IP-pinned egress path. Existing proxy restrictions are never bypassed.")
        "website_no_recipe_metadata" -> ImportProblem(code, "No usable schema.org Recipe metadata was found on this page.", "RecipeBook does not invent ingredients from page text. Use permitted recipe text as fallback.")
        "website_redirect_not_followed" -> ImportProblem(code, "This website redirects to a different URL.", "Paste the final HTTPS recipe-page URL from your browser. Redirect targets are not fetched automatically.")
        "website_access_denied", "website_unreachable", "website_unavailable", "website_encoding_unsupported" -> ImportProblem(code, "The recipe website is inaccessible or cannot be read safely.", "Login walls, anti-bot challenges, compressed responses and unsupported content are not bypassed. Use permitted text instead.")
        "website_crawl_delay" -> ImportProblem(code, "The publisher's crawl-delay limit has been reached.", "Wait before retrying. The service respects the website's requested delay.")
        "service_auth_required" -> ImportProblem(code, "The service address is configured, but this private prototype needs its service access token.", "Save the prototype access token in Import connection. You do not need to enter a service URL or platform API key.")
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
        "timeout" -> ImportProblem(code, "The automatic import request timed out.", "A free Render service may need time to wake after inactivity. Wait and retry; pasted-text fallback remains available.")
        "network_unavailable" -> ImportProblem(code, "The import service could not be reached securely.", "Check its HTTPS address, certificate and Internet connection, or use pasted text.")
        "invalid_service_response", "provider_response_too_large", "source_text_too_large", "invalid_provider_response" -> ImportProblem(code, "The service returned unusable or oversized source data.", "No recipe was extracted. Retry after the service is fixed or use pasted text.")
        else -> ImportProblem("provider_unavailable", "Automatic content access is unavailable for this request.", "The platform/service may be unavailable. Retry later or paste source text you may use.")
    }
}
