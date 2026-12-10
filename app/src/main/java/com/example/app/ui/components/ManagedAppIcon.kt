package com.example.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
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
import com.example.app.ui.theme.SlateCardElevated
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val brandIcons = mapOf(
    "com.facebook.katana" to R.drawable.ic_brand_facebook,
    "com.facebook.orca" to R.drawable.ic_brand_messenger,
    "com.instagram.android" to R.drawable.ic_brand_instagram,
    "com.google.android.youtube" to R.drawable.ic_brand_youtube,
    "com.zhiliaoapp.musically" to R.drawable.ic_brand_tiktok,
    "com.snapchat.android" to R.drawable.ic_brand_snapchat,
    "com.instagram.barcelona" to R.drawable.ic_brand_threads,
    "com.twitter.android" to R.drawable.ic_brand_x,
    "com.reddit.frontpage" to R.drawable.ic_brand_reddit,
    "org.telegram.messenger" to R.drawable.ic_brand_telegram,
    "com.discord" to R.drawable.ic_brand_discord,
    "com.pinterest" to R.drawable.ic_brand_pinterest,
    "tv.twitch.android.app" to R.drawable.ic_brand_twitch,
    "com.brave.browser" to R.drawable.ic_brand_brave,
    "com.android.chrome" to R.drawable.ic_brand_googlechrome,
    "com.google.android.googlequicksearchbox" to R.drawable.ic_brand_google,
    "com.whatsapp" to R.drawable.ic_brand_whatsapp,
    "com.whatsapp.w4b" to R.drawable.ic_brand_whatsapp
)

@Composable
fun ManagedAppIcon(packageName: String, modifier: Modifier = Modifier, size: Dp = 42.dp) {
    val context = LocalContext.current
    val brandIcon = brandIcons[SocialAppCatalog.canonicalPackageFor(packageName)]
    val installedIcon by produceState<ImageBitmap?>(null, packageName, brandIcon, context) {
        value = if (brandIcon != null) null else withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager.getApplicationIcon(packageName).toBitmap(96, 96).asImageBitmap()
            }.getOrNull()
        }
    }
    val bitmap = installedIcon
    Box(
        modifier = modifier.size(size).clip(RoundedCornerShape(size * 0.27f)).background(SlateCardElevated),
        contentAlignment = Alignment.Center
    ) {
        when {
            brandIcon != null -> Image(painterResource(brandIcon), null, Modifier.size(size * 0.56f))
            bitmap != null -> Image(bitmap, null, Modifier.size(size * 0.72f))
            else -> {
                val fallback = when {
                    SocialAppCatalog.isShortFormCapablePackage(packageName) -> Icons.Rounded.PlayCircleOutline
                    SocialAppCatalog.guessCategoryLabel(packageName) == "Browsers" -> Icons.Rounded.Language
                    SocialAppCatalog.guessCategoryLabel(packageName) == "Messaging" -> Icons.Rounded.ChatBubbleOutline
                    else -> Icons.Rounded.Apps
                }
                Icon(fallback, null, Modifier.size(size * 0.52f), tint = IndigoSoft)
            }
        }
    }
}
