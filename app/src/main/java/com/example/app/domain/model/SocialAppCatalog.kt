package com.example.app.domain.model

enum class SocialAppCategory(val label: String) {
    SHORT_VIDEO("Reels & Short Video"),
    SOCIAL_NETWORK("Social Network"),
    MESSAGING("Messaging"),
    STREAMING("Video & Streaming")
}

enum class SocialApp(
    val primaryPackage: String,
    val displayName: String,
    val accentHex: Long,
    val aliases: Set<String>,
    val category: SocialAppCategory,
    val supportsShortFormReels: Boolean
) {
    FACEBOOK(
        primaryPackage = "com.facebook.katana",
        displayName = "Facebook",
        accentHex = 0xFF1877F2,
        aliases = setOf("com.facebook.katana", "com.facebook.lite", "com.facebook.wakizashi"),
        category = SocialAppCategory.SOCIAL_NETWORK,
        supportsShortFormReels = true
    ),
    INSTAGRAM(
        primaryPackage = "com.instagram.android",
        displayName = "Instagram",
        accentHex = 0xFFE4405F,
        aliases = setOf("com.instagram.android", "com.instagram.lite"),
        category = SocialAppCategory.SOCIAL_NETWORK,
        supportsShortFormReels = true
    ),
    YOUTUBE(
        primaryPackage = "com.google.android.youtube",
        displayName = "YouTube",
        accentHex = 0xFFFF2D2D,
        aliases = setOf(
            "com.google.android.youtube",
            "com.google.android.apps.youtube.mango",
            "app.revanced.android.youtube",
            "app.rvx.android.youtube"
        ),
        category = SocialAppCategory.SHORT_VIDEO,
        supportsShortFormReels = true
    ),
    TIKTOK(
        primaryPackage = "com.zhiliaoapp.musically",
        displayName = "TikTok",
        accentHex = 0xFF25F4EE,
        aliases = setOf(
            "com.zhiliaoapp.musically",
            "com.zhiliaoapp.musically.go",
            "com.ss.android.ugc.trill",
            "com.ss.android.ugc.trill.go",
            "com.ss.android.ugc.aweme"
        ),
        category = SocialAppCategory.SHORT_VIDEO,
        supportsShortFormReels = true
    ),
    SNAPCHAT(
        primaryPackage = "com.snapchat.android",
        displayName = "Snapchat",
        accentHex = 0xFFEAB308,
        aliases = setOf("com.snapchat.android"),
        category = SocialAppCategory.SHORT_VIDEO,
        supportsShortFormReels = true
    ),
    THREADS(
        primaryPackage = "com.instagram.barcelona",
        displayName = "Threads",
        accentHex = 0xFF94A3B8,
        aliases = setOf("com.instagram.barcelona"),
        category = SocialAppCategory.SOCIAL_NETWORK,
        supportsShortFormReels = false
    ),
    X_TWITTER(
        primaryPackage = "com.twitter.android",
        displayName = "X (Twitter)",
        accentHex = 0xFF1D9BF0,
        aliases = setOf("com.twitter.android", "com.twitter.android.lite"),
        category = SocialAppCategory.SOCIAL_NETWORK,
        supportsShortFormReels = true
    ),
    REDDIT(
        primaryPackage = "com.reddit.frontpage",
        displayName = "Reddit",
        accentHex = 0xFFFF4500,
        aliases = setOf("com.reddit.frontpage"),
        category = SocialAppCategory.SOCIAL_NETWORK,
        supportsShortFormReels = true
    ),
    LIKEE(
        primaryPackage = "video.like",
        displayName = "Likee",
        accentHex = 0xFFFF2D78,
        aliases = setOf("video.like", "video.like.lite"),
        category = SocialAppCategory.SHORT_VIDEO,
        supportsShortFormReels = true
    ),
    SNACKVIDEO(
        primaryPackage = "com.kwai.bulldog",
        displayName = "SnackVideo",
        accentHex = 0xFFFF7A00,
        aliases = setOf("com.kwai.bulldog", "com.kwai.video", "com.smile.gifmaker"),
        category = SocialAppCategory.SHORT_VIDEO,
        supportsShortFormReels = true
    ),
    MOJ(
        primaryPackage = "in.mohalla.video",
        displayName = "Moj / ShareChat",
        accentHex = 0xFFFF6D00,
        aliases = setOf(
            "in.mohalla.video",
            "in.mohalla.sharechat",
            "com.eterno.shortvideos"
        ),
        category = SocialAppCategory.SHORT_VIDEO,
        supportsShortFormReels = true
    ),
    MESSENGER(
        primaryPackage = "com.facebook.orca",
        displayName = "Messenger",
        accentHex = 0xFF00B2FF,
        aliases = setOf("com.facebook.orca", "com.facebook.mlite"),
        category = SocialAppCategory.MESSAGING,
        supportsShortFormReels = false
    ),
    TELEGRAM(
        primaryPackage = "org.telegram.messenger",
        displayName = "Telegram",
        accentHex = 0xFF26A5E4,
        aliases = setOf(
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "org.thunderdog.challegram"
        ),
        category = SocialAppCategory.MESSAGING,
        supportsShortFormReels = false
    ),
    DISCORD(
        primaryPackage = "com.discord",
        displayName = "Discord",
        accentHex = 0xFF5865F2,
        aliases = setOf("com.discord"),
        category = SocialAppCategory.MESSAGING,
        supportsShortFormReels = false
    ),
    PINTEREST(
        primaryPackage = "com.pinterest",
        displayName = "Pinterest",
        accentHex = 0xFFE60023,
        aliases = setOf("com.pinterest", "com.pinterest.twa"),
        category = SocialAppCategory.SOCIAL_NETWORK,
        supportsShortFormReels = true
    ),
    TWITCH(
        primaryPackage = "tv.twitch.android.app",
        displayName = "Twitch",
        accentHex = 0xFF9146FF,
        aliases = setOf("tv.twitch.android.app"),
        category = SocialAppCategory.STREAMING,
        supportsShortFormReels = false
    );
}

object SocialAppCatalog {
    val entriesList: List<SocialApp> = SocialApp.entries.toList()

    private val KNOWN_GAMES = setOf(
        "com.tencent.ig", "com.pubg.imobile", "com.pubg.krmobile", "com.garena.game.klu",
        "com.dts.freefireth", "com.dts.freefiremax", "com.roblox.client", "com.mojang.minecraftpe",
        "com.mobile.legends", "com.activision.callofduty.shooter", "com.king.candycrushsaga",
        "com.supercell.clashofclans", "com.supercell.clashroyale", "com.supercell.brawlstars",
        "com.ludo.king", "com.konami.pesam", "com.ea.gp.fifamobile"
    )

    fun isKnownGamePackage(packageName: String): Boolean = packageName in KNOWN_GAMES

    private val GENERIC_SHORT_VIDEO_TOKENS = listOf(
        "reels",
        "shorts",
        "tiktok",
        "kwai",
        "likee",
        "triller",
        "chingari",
        "josh",
        "takatak",
        "roposo",
        "sharechat",
        "bitchute",
        "rumble"
    )

    private val EXTRA_MONITORED_PACKAGES = setOf(
        // Popular messaging / chat
        "com.whatsapp",
        "com.whatsapp.w4b",
        "com.viber.voip",
        "com.imo.android.imoim",
        "jp.naver.line.android",
        "org.thoughtcrime.securesms",
        "com.tencent.mm",
        "kik.android",
        // Dating, anonymous chat & live-streaming apps
        "com.tinder",
        "com.bumble.app",
        "com.badoo.mobile",
        "com.grindrapp.android",
        "co.hinge.app",
        "com.okcupid.okcupid",
        "com.tantan.android",
        "com.ftw_and_co.happn",
        "com.sgiggle.production",
        "sg.bigo.live",
        "com.mico.world",
        "com.azarlive.android",
        "com.ome.tv",
        "cool.monkey.android",
        "tv.liveme.app",
        "com.clubhouse.app",
        "com.tumblr",
        "com.quora.android",
        "com.kick.mobile",
        "com.rumble.battles",
        "com.bitchute.app",
        "com.ninegag.android.app",
        "com.imgur.mobile",
        "wp.wattpad",
        "com.naver.linewebtoon",
        // Browsers & private/incognito tools
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "com.brave.browser",
        "org.mozilla.firefox",
        "org.mozilla.firefox_beta",
        "org.mozilla.fenix",
        "org.mozilla.focus",
        "org.mozilla.klar",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.opera.gx",
        "com.microsoft.emmx",
        "com.sec.android.app.sbrowser",
        "com.sec.android.app.sbrowser.beta",
        "com.duckduckgo.mobile.android",
        "com.UCMobile",
        "com.UCMobile.intl",
        "com.uc.browser.en",
        "com.kiwibrowser.browser",
        "com.vivaldi.browser",
        "mark.via.gp",
        "org.cromite.cromite",
        "org.bromite.bromite",
        "com.ecosia.android",
        "org.torproject.torbrowser",
        "org.torproject.android",
        "com.google.android.googlequicksearchbox",
        "com.google.android.apps.searchlite",
        "com.microsoft.bing",
        "com.microsoft.emmx.beta",
        "com.microsoft.emmx.dev",
        "com.microsoft.emmx.canary",
        "org.mozilla.fenix.nightly",
        "com.opera.touch",
        "com.opera.mini.native.beta",
        "com.transsion.phoenix",
        "com.heytap.browser",
        "com.vivo.browser",
        "com.huawei.browser",
        "com.mi.globalbrowser",
        "com.android.browser",
        "com.cloudmosa.puffinFree",
        "com.yandex.searchapp",
        "com.naver.whale",
        "com.yahoo.mobile.client.android.search",
        // VPN / Proxy bypass apps
        "com.cloudflare.onedotonedotonedotone",
        "ch.protonvpn.android",
        "com.nordvpn.android",
        "com.psiphon3",
        "free.vpn.unblock.proxy.turbovpn",
        "com.fast.free.unblock.thunder.vpn"
    )

    private val MONITORED_KEYWORDS = listOf(
        "social", "reels", "short", "tiktok", "kwai", "likee", "chingari", "josh",
        "dating", "tinder", "bumble", "badoo", "grindr", "hinge", "flirt", "crush",
        "match", "hookup", "omegle", "ometv", "azar", "bigo", "livechat", "camgirl",
        "adult", "porn", "xxx", "nsfw", "hentai", "ecchi", "18+", "onlyfans", "fansly",
        "browser", "incognito", "duckduck", "torbrowser", "orbot", "proxy", "vpn",
        "whatsapp", "telegram", "discord", "snapchat", "instagram", "facebook",
        "threads", "reddit", "pinterest", "twitch", "tumblr", "wattpad", "webtoon",
        "netflix", "primevideo", "hotstar", "disney", "hulu", "crunchyroll", "toffee",
        "bongo", "hoichoi", "chorki", "bioscope", "spotify", "kick", "rumble",
        "pubg", "freefire", "roblox", "minecraft", "mobilelegends", "valorant",
        "callofduty", "ludo", "candycrush", "supercell", "clashofclans", "clashroyale",
        "brawlstars", "efootball", "fifa", "bgmi"
    )

    private val IRRELEVANT_UTILITY_KEYWORDS = listOf(
        "calculator", "calendar", "clock", "alarm", "contacts", "dialer",
        "camera", "gallery", "files", "myfiles", "notes", "recorder",
        "flashlight", "weather", "compass", "scanner", "bdjobs", "alljobs",
        "all jobs", "job", "bus simulator", "simulator", "gemini", "maps",
        "translate", "drive", "sheets", "docs", "gmail", "outlook", "bkash",
        "nagad", "rocket", "upay", "settings", "device care", "launcher",
        "keyboard", "gboard", "wallpaper", "theme", "classroom", "zoom",
        "teams", "meet", "office", "word", "excel", "powerpoint", "pdf",
        "authenticator", "chatgpt", "claude", "perplexity", "samsung pass",
        "galaxy store", "wearable", "health", "wellbeing", "messages", "messaging"
    )

    fun isExcludedUtilityApp(packageName: String?, displayName: String = ""): Boolean {
        if (packageName.isNullOrBlank()) return true
        val canonical = canonicalPackageFor(packageName.trim())
        if (isSocialPackage(canonical) || isShortFormCapablePackage(canonical)) return false
        val lowerPkg = canonical.lowercase(java.util.Locale.ROOT)
        if (lowerPkg in EXTRA_MONITORED_PACKAGES || packageName.trim().lowercase(java.util.Locale.ROOT) in EXTRA_MONITORED_PACKAGES) {
            return false
        }
        val combined = "$lowerPkg ${displayName.lowercase(java.util.Locale.ROOT)}"
        return IRRELEVANT_UTILITY_KEYWORDS.any { combined.contains(it) }
    }

    fun isRelevantMonitoredApp(
        packageName: String?,
        displayName: String = "",
        isEntertainmentOrGameCategory: Boolean = false
    ): Boolean {
        if (packageName.isNullOrBlank()) return false
        val canonical = canonicalPackageFor(packageName.trim())
        if (isSocialPackage(canonical) || isShortFormCapablePackage(canonical)) return true
        val lowerPkg = canonical.lowercase(java.util.Locale.ROOT)
        if (lowerPkg in EXTRA_MONITORED_PACKAGES || packageName.trim().lowercase(java.util.Locale.ROOT) in EXTRA_MONITORED_PACKAGES) {
            return true
        }
        val combined = "$lowerPkg ${displayName.lowercase(java.util.Locale.ROOT)}"
        if (IRRELEVANT_UTILITY_KEYWORDS.any { combined.contains(it) }) return false
        if (isEntertainmentOrGameCategory) return true
        return MONITORED_KEYWORDS.any { combined.contains(it) }
    }

    fun findByPackage(packageName: String?): SocialApp? {
        if (packageName.isNullOrBlank()) return null
        val trimmed = packageName.trim()
        return entriesList.firstOrNull { app ->
            trimmed in app.aliases || app.aliases.any { it.equals(trimmed, ignoreCase = true) }
        }
    }

    fun canonicalPackageFor(packageName: String): String {
        return findByPackage(packageName)?.primaryPackage ?: packageName
    }

    fun isSocialPackage(packageName: String?): Boolean {
        return findByPackage(packageName) != null
    }

    fun isShortFormCapablePackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        val known = findByPackage(packageName)
        if (known != null) return known.supportsShortFormReels
        val lower = packageName.lowercase(java.util.Locale.ROOT)
        return GENERIC_SHORT_VIDEO_TOKENS.any { lower.contains(it) } &&
            !isKnownGamePackage(lower) && when (guessCategoryLabel(lower)) {
                "Browsers", "Messaging", "Games" -> false
                else -> true
            }
    }

    fun guessCategoryLabel(packageName: String, displayName: String = ""): String {
        val known = findByPackage(packageName)
        if (known != null) return known.category.label
        val lower = "$packageName $displayName".lowercase(java.util.Locale.ROOT)
        return when {
            lower.contains("browser") || lower.contains("chrome") ||
                lower.contains("firefox") || lower.contains("opera") ||
                lower.contains("duckduckgo") || lower.contains("emmx") ||
                lower.contains("brave") || lower.contains("torbrowser") -> "Browsers"
            lower.contains("tinder") || lower.contains("bumble") ||
                lower.contains("badoo") || lower.contains("grindr") ||
                lower.contains("hinge") || lower.contains("okcupid") ||
                lower.contains("dating") || lower.contains("onlyfans") ||
                lower.contains("fansly") || lower.contains("adult") ||
                lower.contains("porn") || lower.contains("18+") -> "Dating & Adult"
            lower.contains("vpn") || lower.contains("proxy") ||
                lower.contains("psiphon") || lower.contains("orbot") ||
                lower.contains("onedot") -> "VPN & Proxy"
            lower.contains("whatsapp") || lower.contains("viber") ||
                lower.contains("imo") || lower.contains("signal") ||
                lower.contains("line") || lower.contains("chat") -> "Messaging"
            lower.contains("netflix") || lower.contains("video") ||
                lower.contains("stream") || lower.contains("reels") ||
                lower.contains("shorts") || lower.contains("tube") ||
                lower.contains("bigo") || lower.contains("azar") ||
                lower.contains("spotify") -> "Reels & Video"
            lower.contains("game") || lower.contains("pubg") ||
                lower.contains("freefire") || lower.contains("roblox") ||
                lower.contains("minecraft") -> "Games"
            else -> "Other Apps"
        }
    }

    fun allPrimaryPackages(): List<String> = entriesList.map { it.primaryPackage }

    fun allTrackedPackagesIncludingAliases(): Set<String> =
        entriesList.flatMap { it.aliases }.toSet()

    fun expandWithAliases(packages: Set<String>): Set<String> {
        val result = packages.toMutableSet()
        for (pkg in packages) {
            val social = findByPackage(pkg)
            if (social != null) {
                result.addAll(social.aliases)
            }
        }
        return result
    }
}
