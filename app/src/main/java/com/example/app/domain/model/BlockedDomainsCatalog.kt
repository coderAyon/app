package com.example.app.domain.model

object BlockedDomainsCatalog {

    val FACEBOOK_DOMAINS = setOf("facebook.com", "fb.com", "fbcdn.net", "messenger.com")
    val INSTAGRAM_DOMAINS = setOf("instagram.com", "cdninstagram.com")
    val YOUTUBE_DOMAINS = setOf("youtube.com", "youtu.be", "youtube-nocookie.com", "ytimg.com", "googlevideo.com")
    val TIKTOK_DOMAINS = setOf("tiktok.com", "tiktokcdn.com", "tiktokv.com", "musical.ly")

    val ALL_SOCIAL_WEB_DOMAINS: Set<String> =
        FACEBOOK_DOMAINS + INSTAGRAM_DOMAINS + YOUTUBE_DOMAINS + TIKTOK_DOMAINS

    val ADULT_AND_GAMBLING_DOMAINS: Set<String> = setOf(
        "pornhub.com",
        "xvideos.com",
        "xnxx.com",
        "xhamster.com",
        "redtube.com",
        "youporn.com",
        "onlyfans.com",
        "chaturbate.com",
        "bet365.com",
        "1xbet.com",
        "stake.com",
        "draftkings.com"
    )

    fun domainsForPackage(pkg: String): Set<String> {
        return when (SocialAppCatalog.findByPackage(pkg)) {
            SocialApp.FACEBOOK -> FACEBOOK_DOMAINS
            SocialApp.INSTAGRAM -> INSTAGRAM_DOMAINS
            SocialApp.YOUTUBE -> YOUTUBE_DOMAINS
            SocialApp.TIKTOK -> TIKTOK_DOMAINS
            null -> emptySet()
        }
    }

    fun normalizeDomain(raw: String): String {
        val cleaned = raw.trim().lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .substringBefore("?")
            .substringBefore(":")
            .removePrefix("www.")
            .removePrefix("m.")
            .trim('.')
        return if (cleaned.contains('.') && cleaned.length >= 4 && !cleaned.contains(' ')) {
            cleaned
        } else {
            ""
        }
    }
}
