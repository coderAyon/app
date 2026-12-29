package com.example.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** The one background behind every lock and PIN screen, also behind the lock overlay. */
object LockBackdropStyle {
    const val BASE = 0xFFC8D3FF.toInt()

    /** Color and the height where the wave starts, as a part of the screen. */
    val WAVES = listOf(0xFFA5B3F5.toInt() to 0.64f, 0xFF7F90E8.toInt() to 0.82f)
}

fun Modifier.lockBackdrop(): Modifier = drawWithCache {
    val waves = LockBackdropStyle.WAVES.map { (color, top) -> Color(color) to wavePath(size, top) }
    onDrawBehind {
        drawRect(Color(LockBackdropStyle.BASE))
        waves.forEach { (color, path) -> drawPath(path, color) }
    }
}

private fun wavePath(size: Size, top: Float) = Path().apply {
    val w = size.width
    val h = size.height
    moveTo(0f, h * top)
    cubicTo(w * 0.35f, h * (top - 0.13f), w * 0.72f, h * (top + 0.16f), w, h * (top - 0.02f))
    lineTo(w, h)
    lineTo(0f, h)
    close()
}

/** A PIN question over the whole screen. */
@Composable
fun LockDialog(onDismissRequest: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier.fillMaxSize().lockBackdrop().safeDrawingPadding(),
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}
