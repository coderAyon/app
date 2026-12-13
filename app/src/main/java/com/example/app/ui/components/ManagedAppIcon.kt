package com.example.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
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
fun ManagedAppIcon(packageName: String, modifier: Modifier = Modifier, size: Dp = 42.dp, syncedIcon: String? = null) {
    val context = LocalContext.current
    val brandStyle = brandStyles[SocialAppCatalog.canonicalPackageFor(packageName)]
    val installedIcon by produceState<ImageBitmap?>(null, packageName, syncedIcon, context) {
        value = null
        value = withContext(Dispatchers.IO) {
            AvatarImageCodec.decodeBase64ToImageBitmap(syncedIcon, 48) ?: runCatching {
                context.packageManager.getApplicationIcon(packageName).toBitmap(96, 96).asImageBitmap()
            }.getOrNull()
        }
    }
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        val bitmap = installedIcon
        when {
            bitmap != null -> Image(bitmap, null, Modifier.size(size * 0.94f))
            brandStyle != null -> Image(
                painter = painterResource(brandStyle.resId),
                contentDescription = null,
                modifier = Modifier.size(size * 0.72f),
                colorFilter = ColorFilter.tint(brandStyle.tint)
            )
            else -> {
                val fallback = when {
                    SocialAppCatalog.isShortFormCapablePackage(packageName) -> Icons.Rounded.PlayCircleOutline
                    SocialAppCatalog.guessCategoryLabel(packageName) == "Browsers" -> Icons.Rounded.Language
                    SocialAppCatalog.guessCategoryLabel(packageName) == "Messaging" -> Icons.Rounded.ChatBubbleOutline
                    else -> Icons.Rounded.Apps
                }
                Icon(fallback, null, Modifier.size(size * 0.62f), tint = IndigoSoft)
            }
        }
    }
}
