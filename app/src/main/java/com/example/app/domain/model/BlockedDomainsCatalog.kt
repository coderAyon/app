package com.example.app.domain.model

import java.util.Locale

object BlockedDomainsCatalog {

    val FACEBOOK_DOMAINS = setOf("facebook.com", "fb.com", "fbcdn.net", "messenger.com")
    val INSTAGRAM_DOMAINS = setOf("instagram.com", "cdninstagram.com")
    val YOUTUBE_DOMAINS = setOf("youtube.com", "youtu.be", "youtube-nocookie.com", "ytimg.com", "googlevideo.com")
    val TIKTOK_DOMAINS = setOf("tiktok.com", "tiktokcdn.com", "tiktokv.com", "musical.ly")
    val SNAPCHAT_DOMAINS = setOf("snapchat.com", "sc-cdn.net")
    val THREADS_DOMAINS = setOf("threads.net", "threads.com")
    val X_TWITTER_DOMAINS = setOf("x.com", "twitter.com", "twimg.com", "t.co")
    val REDDIT_DOMAINS = setOf("reddit.com", "redd.it", "redditmedia.com")
    val LIKEE_DOMAINS = setOf("likee.video", "like.video")
    val SNACKVIDEO_DOMAINS = setOf("snackvideo.com", "kwai.com")
    val MOJ_DOMAINS = setOf("mojapp.in", "sharechat.com")
    val TELEGRAM_DOMAINS = setOf("t.me", "telegram.org", "web.telegram.org")
    val DISCORD_DOMAINS = setOf("discord.com", "discordapp.com", "discord.gg")
    val PINTEREST_DOMAINS = setOf("pinterest.com", "pin.it", "pinimg.com")
    val TWITCH_DOMAINS = setOf("twitch.tv", "ttvnw.net")

    val ALL_SOCIAL_WEB_DOMAINS: Set<String> =
        FACEBOOK_DOMAINS + INSTAGRAM_DOMAINS + YOUTUBE_DOMAINS + TIKTOK_DOMAINS +
            SNAPCHAT_DOMAINS + THREADS_DOMAINS + X_TWITTER_DOMAINS + REDDIT_DOMAINS +
            LIKEE_DOMAINS + SNACKVIDEO_DOMAINS + MOJ_DOMAINS + TELEGRAM_DOMAINS +
            DISCORD_DOMAINS + PINTEREST_DOMAINS + TWITCH_DOMAINS

    /** Blocks browser DoH endpoints so browsers use standard UDP:53 DNS filtered by ShieldGuard. */
    val DOH_BYPASS_DOMAINS: Set<String> = setOf(
        "dns.google",
        "dns.google.com",
        "cloudflare-dns.com",
        "1dot1dot1dot1.cloudflare-dns.com",
        "mozilla.cloudflare-dns.com",
        "chrome.cloudflare-dns.com",
        "odoh.cloudflare-dns.com",
        "dns.quad9.net",
        "dns9.quad9.net",
        "dns10.quad9.net",
        "dns11.quad9.net",
        "doh.opendns.com",
        "doh.cleanbrowsing.org",
        "family-filter-dns.cleanbrowsing.org",
        "dns.adguard.com",
        "dns.adguard-dns.com",
        "unfiltered.adguard-dns.com",
        "dns.nextdns.io",
        "doh.mullvad.net",
        "dns.sb",
        "doh.dns.sb",
        "doh.libredns.gr"
    )

    val ADULT_AND_GAMBLING_DOMAINS: Set<String> = setOf(
        "pornhub.com",
        "xvideos.com",
        "xvideos2.com",
        "xvideos3.com",
        "xnxx.com",
        "xnxx2.com",
        "xhamster.com",
        "xhamster2.com",
        "xhamster3.com",
        "redtube.com",
        "youporn.com",
        "tube8.com",
        "xtube.com",
        "spankbang.com",
        "eporner.com",
        "youjizz.com",
        "beeg.com",
        "tnaflix.com",
        "empflix.com",
        "drtuber.com",
        "nuvid.com",
        "sunporno.com",
        "txxx.com",
        "hqporner.com",
        "ixxx.com",
        "motherless.com",
        "4tube.com",
        "keezmovies.com",
        "brazzers.com",
        "bangbros.com",
        "realitykings.com",
        "naughtyamerica.com",
        "onlyfans.com",
        "fansly.com",
        "chaturbate.com",
        "stripchat.com",
        "bongacams.com",
        "livejasmin.com",
        "myfreecams.com",
        "camsoda.com",
        "cam4.com",
        "hentaihaven.xxx",
        "nhentai.net",
        "rule34.xxx",
        "hanime.tv",
        "erome.com",
        "fapello.com",
        "missav.com",
        "javhd.com",
        "redgifs.com",
        "imagefap.com",
        "gelbooru.com",
        "danbooru.donmai.us",
        "e621.net",
        "coomer.su",
        "coomer.st",
        "coomer.party",
        "kemono.su",
        "kemono.party",
        "bunkr.cr",
        "bunkr.si",
        "bunkr.sk",
        "simpcity.su",
        "thothub.to",
        "thothub.tv",
        "literotica.com",
        "asstr.org",
        "sexstories.com",
        "indiansexstories.net",
        "antarvasna.com",
        "banglachoti.com",
        "scrolller.com",
        "luscious.net",
        "sankakucomplex.com",
        "hitomi.la",
        "e-hentai.org",
        "exhentai.org",
        "bet365.com",
        "1xbet.com",
        "stake.com",
        "draftkings.com",
        "melbet.com",
        "betway.com"
    )

    private val ADULT_TLDS = listOf(".xxx", ".porn", ".adult", ".sex", ".sexy")

    private val ADULT_HOST_KEYWORDS = listOf(
        "pornhub",
        "xvideos",
        "xhamster",
        "redtube",
        "youporn",
        "spankbang",
        "eporner",
        "youjizz",
        "chaturbate",
        "stripchat",
        "bongacams",
        "livejasmin",
        "myfreecams",
        "camsoda",
        "brazzers",
        "bangbros",
        "onlyfans",
        "nhentai",
        "rule34",
        "hentai",
        "hqporner",
        "motherless",
        "fapello",
        "missav",
        "javhd",
        "hanime",
        "xnxx",
        "txxx",
        "ixxx",
        "porn",
        "redgifs",
        "imagefap",
        "gelbooru",
        "danbooru",
        "coomer",
        "kemono",
        "bunkr",
        "literotica",
        "sexstor",
        "antarvasna",
        "choti",
        "thothub",
        "simpcity",
        "sankaku",
        "exhentai"
    )

    fun isAdultDomainHost(domain: String): Boolean {
        val clean = domain.trim().lowercase(Locale.ROOT).trimEnd('.')
        if (clean.isBlank() || !clean.contains('.')) return false
        if (AdultContentClassifier.isTrustedReferenceHost(clean)) return false
        if (ADULT_TLDS.any { clean.endsWith(it) }) return true
        if (ADULT_HOST_KEYWORDS.any { token -> clean.contains(token) }) return true
        return AdultContentClassifier.isAdultDomainHost(clean)
    }

    /** False for the servers a social app talks to by itself, such as a video or chat server; nobody visits those. */
    fun isWebsiteVisit(host: String): Boolean {
        val clean = host.trim().lowercase(Locale.ROOT).trimEnd('.')
        val isSocial = ALL_SOCIAL_WEB_DOMAINS.any { clean == it || clean.endsWith(".$it") }
        return !isSocial || normalizeDomain(clean) in ALL_SOCIAL_WEB_DOMAINS
    }

    fun domainsForPackage(pkg: String): Set<String> {
        return when (SocialAppCatalog.findByPackage(pkg)) {
            SocialApp.FACEBOOK -> FACEBOOK_DOMAINS
            SocialApp.INSTAGRAM -> INSTAGRAM_DOMAINS
            SocialApp.YOUTUBE -> YOUTUBE_DOMAINS
            SocialApp.TIKTOK -> TIKTOK_DOMAINS
            SocialApp.SNAPCHAT -> SNAPCHAT_DOMAINS
            SocialApp.THREADS -> THREADS_DOMAINS
            SocialApp.X_TWITTER -> X_TWITTER_DOMAINS
            SocialApp.REDDIT -> REDDIT_DOMAINS
            SocialApp.LIKEE -> LIKEE_DOMAINS
            SocialApp.SNACKVIDEO -> SNACKVIDEO_DOMAINS
            SocialApp.MOJ -> MOJ_DOMAINS
            SocialApp.MESSENGER -> FACEBOOK_DOMAINS
            SocialApp.TELEGRAM -> TELEGRAM_DOMAINS
            SocialApp.DISCORD -> DISCORD_DOMAINS
            SocialApp.PINTEREST -> PINTEREST_DOMAINS
            SocialApp.TWITCH -> TWITCH_DOMAINS
            null -> emptySet()
        }
    }

    fun normalizeDomain(raw: String): String {
        var cleaned = raw.trim().lowercase(Locale.ROOT)
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .substringBefore("?")
            .substringBefore("#")
            .substringAfterLast("@")
            .substringBefore(":")
            .trim('.')
        if (cleaned.startsWith("www.") && cleaned.count { it == '.' } >= 2) {
            cleaned = cleaned.removePrefix("www.")
        }
        if (cleaned.startsWith("mobile.") && cleaned.count { it == '.' } >= 2) {
            cleaned = cleaned.removePrefix("mobile.")
        } else if (cleaned.startsWith("m.") && cleaned.count { it == '.' } >= 2) {
            cleaned = cleaned.removePrefix("m.")
        }
        cleaned = cleaned.trim('.')
        return if (cleaned.contains('.') && cleaned.length >= 4 && !cleaned.contains(' ')) {
            cleaned
        } else {
            ""
        }
    }
}
