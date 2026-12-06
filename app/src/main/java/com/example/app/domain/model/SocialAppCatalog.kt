package com.example.app.domain.model

enum class SocialApp(
    val primaryPackage: String,
    val displayName: String,
    val accentHex: Long,
    val aliases: Set<String>
) {
    FACEBOOK(
        primaryPackage = "com.facebook.katana",
        displayName = "Facebook",
        accentHex = 0xFF1877F2,
        aliases = setOf("com.facebook.katana", "com.facebook.lite")
    ),
    INSTAGRAM(
        primaryPackage = "com.instagram.android",
        displayName = "Instagram",
        accentHex = 0xFFE4405F,
        aliases = setOf("com.instagram.android")
    ),
    YOUTUBE(
        primaryPackage = "com.google.android.youtube",
        displayName = "YouTube",
        accentHex = 0xFFFF2D2D,
        aliases = setOf("com.google.android.youtube")
    ),
    TIKTOK(
        primaryPackage = "com.zhiliaoapp.musically",
        displayName = "TikTok",
        accentHex = 0xFF25F4EE,
        aliases = setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")
    );
}

object SocialAppCatalog {
    val entriesList: List<SocialApp> = SocialApp.entries.toList()

    fun findByPackage(packageName: String?): SocialApp? {
        if (packageName.isNullOrBlank()) return null
        return entriesList.firstOrNull { packageName in it.aliases }
    }

    fun canonicalPackageFor(packageName: String): String {
        return findByPackage(packageName)?.primaryPackage ?: packageName
    }

    fun isSocialPackage(packageName: String?): Boolean {
        return findByPackage(packageName) != null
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
