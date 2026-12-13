package com.example.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.IndigoBright
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.MidnightSlate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.min

object AvatarImageCodec {
    private const val TARGET_SIZE_PX = 224
    private const val JPEG_QUALITY = 80

    suspend fun encodePickedImageToBase64(context: Context, uri: Uri): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val decoded = decodeBitmapBounded(context, uri) ?: return@runCatching null
                val square = centerCropSquare(decoded)
                val scaled = if (square.width != TARGET_SIZE_PX || square.height != TARGET_SIZE_PX) {
                    Bitmap.createScaledBitmap(square, TARGET_SIZE_PX, TARGET_SIZE_PX, true)
                } else {
                    square
                }
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                if (scaled !== square) scaled.recycle()
                if (square !== decoded) square.recycle()
                decoded.recycle()
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            }.getOrNull()
        }

    // A list of 48 px synced icons can share the same budget as a few full-size avatars.
    private val decodedBitmapCache = object : android.util.LruCache<String, ImageBitmap>(5 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    fun normalizeBase64Payload(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.substringAfter("base64,", raw).trim()
    }

    private fun cacheKey(base64: String): String = "${base64.length}:${base64.hashCode()}"

    fun peekCachedBitmap(base64: String?): ImageBitmap? {
        val clean = normalizeBase64Payload(base64)
        if (clean.isEmpty()) return null
        return decodedBitmapCache.get(cacheKey(clean))
    }

    fun decodeBase64ToImageBitmap(base64: String?, maxDimPx: Int = TARGET_SIZE_PX): ImageBitmap? {
        val clean = normalizeBase64Payload(base64)
        if (clean.isEmpty()) return null
        val key = cacheKey(clean)
        decodedBitmapCache.get(key)?.let { return it }
        return runCatching {
            val bytes = runCatching { Base64.decode(clean, Base64.DEFAULT) }
                .recoverCatching { Base64.decode(clean, Base64.URL_SAFE or Base64.NO_WRAP) }
                .getOrNull() ?: return@runCatching null
            if (bytes.isEmpty()) return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sampleSize = 1
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxSide > 0 && maxSide / sampleSize > maxDimPx) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
            if (decoded != null) {
                decodedBitmapCache.put(key, decoded)
            }
            decoded
        }.getOrNull()
    }

    private fun decodeBitmapBounded(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val maxDim = maxOf(info.size.width, info.size.height)
                if (maxDim > 512) {
                    val scale = 512f / maxDim.toFloat()
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1)
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        var sampleSize = 1
        val maxSide = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        while (maxSide / sampleSize > 512) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }

    private fun centerCropSquare(bitmap: Bitmap): Bitmap {
        val size = min(bitmap.width, bitmap.height)
        val xOffset = (bitmap.width - size) / 2
        val yOffset = (bitmap.height - size) / 2
        return Bitmap.createBitmap(bitmap, xOffset, yOffset, size, size)
    }
}

@Composable
fun rememberDecodedBase64Bitmap(base64: String?): ImageBitmap? {
    val cached = remember(base64) { AvatarImageCodec.peekCachedBitmap(base64) }
    val state by produceState<ImageBitmap?>(initialValue = cached, key1 = base64) {
        value = if (base64.isNullOrBlank()) {
            null
        } else {
            AvatarImageCodec.peekCachedBitmap(base64) ?: withContext(Dispatchers.Default) {
                AvatarImageCodec.decodeBase64ToImageBitmap(base64)
            }
        }
    }
    return state
}

@Composable
fun CircularParentAvatar(
    nickname: String,
    avatarBase64: String,
    size: Dp = 44.dp,
    showEditBadge: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val imageBitmap = rememberDecodedBase64Bitmap(avatarBase64)
    val initials = remember(nickname) {
        val parts = nickname.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        when {
            parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase()
            parts.isNotEmpty() -> parts[0].take(2).uppercase()
            else -> "P"
        }
    }

    Box(
        modifier = Modifier
            .size(size)
            .let { mod ->
                if (onClick != null) mod.clip(CircleShape).clickable(onClick = onClick) else mod
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(ElectricIndigo, IndigoBright)
                    )
                )
                .border(
                    width = if (size >= 72.dp) 2.5.dp else 1.5.dp,
                    brush = Brush.linearGradient(listOf(IndigoSoft, EmeraldSafe)),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (imageBitmap != null) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = "Parent profile photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
            } else {
                Text(
                    text = initials,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = (size.value * 0.36f).sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color.White
                )
            }
        }

        if (showEditBadge) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size((size.value * 0.34f).dp),
                shape = CircleShape,
                color = ElectricIndigo,
                border = BorderStroke(2.dp, MidnightSlate)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit avatar",
                        tint = Color.White,
                        modifier = Modifier.size((size.value * 0.18f).dp)
                    )
                }
            }
        }
    }
}
