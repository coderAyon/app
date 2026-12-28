package com.example.app.ui.components

import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.app.R
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.ui.theme.IndigoSoft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class BrandIconStyle(val resId: Int, val tint: Color)

// A 96 px ARGB icon costs 36 KiB. Keep enough entries for typical installed app lists
// and remember missing remote packages so scrolling does not repeatedly query PackageManager.
private val localIcons = LruCache<String, ImageBitmap>(160)
private val missingLocalIcons = java.util.Collections.synchronizedSet(HashSet<String>())
private var localIconRevision by mutableIntStateOf(0)

internal fun invalidateLocalAppIcon(packageName: String) {
    val canonical = SocialAppCatalog.canonicalPackageFor(packageName)
    localIcons.remove(packageName)
    localIcons.remove(canonical)
    missingLocalIcons.remove(packageName)
    missingLocalIcons.remove(canonical)
    localIconRevision++
}

private val brandStyles = mapOf(
    "com.facebook.katana" to BrandIconStyle(R.drawable.ic_brand_facebook, Color(0xFF1877F2)),
    "com.facebook.orca" to BrandIconStyle(R.drawable.ic_brand_messenger, Color(0xFF7C3AED)),
    "com.instagram.android" to BrandIconStyle(R.drawable.ic_brand_instagram, Color(0xFFDD2A7B)),
    "com.google.android.youtube" to BrandIconStyle(R.drawable.ic_brand_youtube, Color.Red),
    "com.zhiliaoapp.musically" to BrandIconStyle(R.drawable.ic_brand_tiktok, Color(0xFF18181B)),
    "com.snapchat.android" to BrandIconStyle(R.drawable.ic_brand_snapchat, Color(0xFF776700)),
    "com.instagram.barcelona" to BrandIconStyle(R.drawable.ic_brand_threads, Color(0xFF18181B)),
    "com.twitter.android" to BrandIconStyle(R.drawable.ic_brand_x, Color(0xFF111827)),
    "com.reddit.frontpage" to BrandIconStyle(R.drawable.ic_brand_reddit, Color(0xFFFF4500)),
    "org.telegram.messenger" to BrandIconStyle(R.drawable.ic_brand_telegram, Color(0xFF229ED9)),
    "com.discord" to BrandIconStyle(R.drawable.ic_brand_discord, Color(0xFF5865F2)),
    "com.pinterest" to BrandIconStyle(R.drawable.ic_brand_pinterest, Color(0xFFE60023)),
    "tv.twitch.android.app" to BrandIconStyle(R.drawable.ic_brand_twitch, Color(0xFF9146FF)),
    "com.brave.browser" to BrandIconStyle(R.drawable.ic_brand_brave, Color(0xFFFB542B)),
    "com.android.chrome" to BrandIconStyle(R.drawable.ic_brand_googlechrome, Color(0xFF16A34A)),
    "com.google.android.googlequicksearchbox" to BrandIconStyle(R.drawable.ic_brand_google, Color(0xFF2563EB)),
    "com.whatsapp" to BrandIconStyle(R.drawable.ic_brand_whatsapp, Color(0xFF159B53)),
    "com.whatsapp.w4b" to BrandIconStyle(R.drawable.ic_brand_whatsapp, Color(0xFF159B53))
)

@Composable
private fun rememberAppIcon(packageName: String, syncedIcon: String?): ImageBitmap? {
    val context = LocalContext.current
    val revision = localIconRevision
    val syncCacheHit = remember(syncedIcon) {
        if (syncedIcon.isNullOrEmpty()) null else AvatarImageCodec.peekCachedBitmap(syncedIcon)
    }
    if (syncCacheHit != null) return syncCacheHit

    val localCacheHit = remember(packageName, syncedIcon, revision) {
        if (syncedIcon.isNullOrEmpty()) localIcons.get(packageName) else null
    }
    if (localCacheHit != null) return localCacheHit

    if (syncedIcon.isNullOrEmpty() && packageName in missingLocalIcons) {
        return null
    }

    val loaded by produceState<ImageBitmap?>(initialValue = null, packageName, syncedIcon, revision, context) {
        val synced = if (syncedIcon.isNullOrEmpty()) null else withContext(Dispatchers.Default) {
            AvatarImageCodec.decodeBase64ToImageBitmap(syncedIcon, 48)
        }
        if (synced != null) {
            value = synced
            return@produceState
        }
        val fromCache = localIcons.get(packageName)
        if (fromCache != null) {
            value = fromCache
            return@produceState
        }
        if (packageName in missingLocalIcons) {
            value = null
            return@produceState
        }
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager.getApplicationIcon(packageName).toBitmap(96, 96).apply { prepareToDraw() }.asImageBitmap()
            }.getOrNull()
        }
        if (revision == localIconRevision) {
            if (decoded != null) {
                missingLocalIcons.remove(packageName)
                localIcons.put(packageName, decoded)
            } else {
                missingLocalIcons.add(packageName)
            }
        }
        value = decoded
    }
    return loaded
}

@Composable
fun ManagedAppIcon(packageName: String, modifier: Modifier = Modifier, size: Dp = 42.dp, syncedIcon: String? = null) {
    val installedIcon = rememberAppIcon(packageName, syncedIcon)
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        if (installedIcon != null) {
            Image(installedIcon, null, Modifier.size(size * 0.94f))
        } else {
            val brandStyle = remember(packageName) { brandStyles[SocialAppCatalog.canonicalPackageFor(packageName)] }
            if (brandStyle != null) {
                Image(
                    painter = painterResource(brandStyle.resId),
                    contentDescription = null,
                    modifier = Modifier.size(size * 0.72f),
                    colorFilter = ColorFilter.tint(brandStyle.tint)
                )
            } else {
                val fallback = remember(packageName) {
                    if (SocialAppCatalog.isShortFormCapablePackage(packageName)) Icons.Rounded.PlayCircleOutline
                    else when (SocialAppCatalog.guessCategoryLabel(packageName)) {
                        "Browsers" -> Icons.Outlined.Language
                        "Messaging" -> Icons.Rounded.ChatBubbleOutline
                        else -> Icons.Rounded.Apps
                    }
                }
                Icon(fallback, null, Modifier.size(size * 0.62f), tint = IndigoSoft)
            }
        }
    }
}
