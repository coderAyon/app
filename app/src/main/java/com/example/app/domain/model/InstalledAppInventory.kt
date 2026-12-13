package com.example.app.domain.model

data class InstalledAppInventory(
    val apps: Map<String, String>,
    val gamePackages: Set<String>,
    val icons: Map<String, String> = emptyMap(),
    val socialPackages: Set<String> = SocialAppCatalog.socialPackagesFor(apps, gamePackages)
)

data class DailyAppTimeLimit(val minutes: Int, val unlockedUntil: Long) {
    fun appliesAt(nowMs: Long): Boolean = unlockedUntil <= nowMs

    fun remainingMs(usageMs: Long): Long = minutes * 60_000L - usageMs
}
