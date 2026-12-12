package com.example.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Brush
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
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCardElevated
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class BrandIconStyle(
    val resId: Int,
    val bgStart: Color,
    val bgEnd: Color,
    val tint: Color? = null,
    val borderColor: Color = Color.Transparent
)

private val brandStyles = mapOf(
    "com.facebook.katana" to BrandIconStyle(
        resId = R.drawable.ic_brand_facebook,
        bgStart = Color(0xFFEDF4FF),
        bgEnd = Color(0xFFE4EEFF),
        tint = Color(0xFF1877F2),
        borderColor = Color(0xFFD6E4FF)
    ),
    "com.facebook.orca" to BrandIconStyle(
        resId = R.drawable.ic_brand_messenger,
        bgStart = Color(0xFFEEF2FF),
        bgEnd = Color(0xFFF3E8FF),
        tint = Color(0xFF7C3AED),
        borderColor = Color(0xFFE0E7FF)
    ),
    "com.instagram.android" to BrandIconStyle(
        resId = R.drawable.ic_brand_instagram,
        bgStart = Color(0xFFF58529),
        bgEnd = Color(0xFFDD2A7B),
        tint = Color.White
    ),
    "com.google.android.youtube" to BrandIconStyle(
        resId = R.drawable.ic_brand_youtube,
        bgStart = Color(0xFFFFF1F2),
        bgEnd = Color(0xFFFFE4E6),
        tint = Color(0xFFFF0000),
        borderColor = Color(0xFFFECDD3)
    ),
    "com.zhiliaoapp.musically" to BrandIconStyle(
        resId = R.drawable.ic_brand_tiktok,
        bgStart = Color(0xFF18181B),
        bgEnd = Color(0xFF09090B),
        tint = Color.White
    ),
    "com.snapchat.android" to BrandIconStyle(
        resId = R.drawable.ic_brand_snapchat,
        bgStart = Color(0xFFFFF799),
        bgEnd = Color(0xFFFFF04D),
        tint = Color(0xFF111827),
        borderColor = Color(0xFFFDE047)
    ),
    "com.instagram.barcelona" to BrandIconStyle(
        resId = R.drawable.ic_brand_threads,
        bgStart = Color(0xFF18181B),
        bgEnd = Color(0xFF0F172A),
        tint = Color.White
    ),
    "com.twitter.android" to BrandIconStyle(
        resId = R.drawable.ic_brand_x,
        bgStart = Color(0xFF111827),
        bgEnd = Color(0xFF1E293B),
        tint = Color.White
    ),
    "com.reddit.frontpage" to BrandIconStyle(
        resId = R.drawable.ic_brand_reddit,
        bgStart = Color(0xFFFFF1EC),
        bgEnd = Color(0xFFFFE4D9),
        tint = Color(0xFFFF4500),
        borderColor = Color(0xFFFED7AA)
    ),
    "org.telegram.messenger" to BrandIconStyle(
        resId = R.drawable.ic_brand_telegram,
        bgStart = Color(0xFFEAF7FF),
        bgEnd = Color(0xFFDDF2FF),
        tint = Color(0xFF229ED9),
        borderColor = Color(0xFFBAE6FD)
    ),
    "com.discord" to BrandIconStyle(
        resId = R.drawable.ic_brand_discord,
        bgStart = Color(0xFFEEF0FF),
        bgEnd = Color(0xFFE2E5FF),
        tint = Color(0xFF5865F2),
        borderColor = Color(0xFFC7D2FE)
    ),
    "com.pinterest" to BrandIconStyle(
        resId = R.drawable.ic_brand_pinterest,
        bgStart = Color(0xFFFFF0F3),
        bgEnd = Color(0xFFFFE4E9),
        tint = Color(0xFFE60023),
        borderColor = Color(0xFFFECDD3)
    ),
    "tv.twitch.android.app" to BrandIconStyle(
        resId = R.drawable.ic_brand_twitch,
        bgStart = Color(0xFFF5EFFF),
        bgEnd = Color(0xFFEDE2FF),
        tint = Color(0xFF9146FF),
        borderColor = Color(0xFFDDD6FE)
    ),
    "com.brave.browser" to BrandIconStyle(
        resId = R.drawable.ic_brand_brave,
        bgStart = Color(0xFFFFF2ED),
        bgEnd = Color(0xFFFFE5DC),
        tint = Color(0xFFFB542B),
        borderColor = Color(0xFFFED7AA)
    ),
    "com.android.chrome" to BrandIconStyle(
        resId = R.drawable.ic_brand_googlechrome,
        bgStart = Color(0xFFECFDF5),
        bgEnd = Color(0xFFE0F2FE),
        tint = Color(0xFF16A34A),
        borderColor = Color(0xFFBBF7D0)
    ),
    "com.google.android.googlequicksearchbox" to BrandIconStyle(
        resId = R.drawable.ic_brand_google,
        bgStart = Color(0xFFEFF6FF),
        bgEnd = Color(0xFFE0EDFF),
        tint = Color(0xFF2563EB),
        borderColor = Color(0xFFBFDBFE)
    ),
    "com.whatsapp" to BrandIconStyle(
        resId = R.drawable.ic_brand_whatsapp,
        bgStart = Color(0xFF25D366),
        bgEnd = Color(0xFF16A34A),
        tint = Color.White
    ),
    "com.whatsapp.w4b" to BrandIconStyle(
        resId = R.drawable.ic_brand_whatsapp,
        bgStart = Color(0xFF25D366),
        bgEnd = Color(0xFF16A34A),
        tint = Color.White
    )
)

@Composable
fun ManagedAppIcon(packageName: String, modifier: Modifier = Modifier, size: Dp = 42.dp, syncedIcon: String? = null) {
    val context = LocalContext.current
    val brandStyle = brandStyles[SocialAppCatalog.canonicalPackageFor(packageName)]
    val installedIcon by produceState<ImageBitmap?>(null, packageName, syncedIcon, context) {
        value = null
        value = withContext(Dispatchers.IO) {
            AvatarImageCodec.decodeBase64ToImageBitmap(syncedIcon, 48) ?: if (brandStyle != null) null else runCatching {
                context.packageManager.getApplicationIcon(packageName).toBitmap(96, 96).asImageBitmap()
            }.getOrNull()
        }
    }
    val bitmap = installedIcon
    val cornerShape = RoundedCornerShape(size * 0.28f)
    val bgBrush = if (brandStyle != null) {
        Brush.linearGradient(listOf(brandStyle.bgStart, brandStyle.bgEnd))
    } else {
        Brush.linearGradient(listOf(SlateCardElevated, SlateCardElevated))
    }
    val borderColor = brandStyle?.borderColor?.takeIf { it != Color.Transparent } ?: SlateBorder.copy(alpha = 0.65f)

    Box(
        modifier = modifier
            .size(size)
            .clip(cornerShape)
            .background(bgBrush)
            .border(BorderStroke(1.dp, borderColor), cornerShape),
        contentAlignment = Alignment.Center
    ) {
        when {
            bitmap != null -> Image(bitmap, null, Modifier.size(size * 0.78f))
            brandStyle != null -> Image(
                painter = painterResource(brandStyle.resId),
                contentDescription = null,
                modifier = Modifier.size(size * 0.54f),
                colorFilter = brandStyle.tint?.let { ColorFilter.tint(it) }
            )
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
