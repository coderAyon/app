package com.example.app.ui.prayer

import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.background
import android.text.format.DateFormat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.domain.model.Prayer
import com.example.app.domain.model.PrayerTime
import com.example.app.domain.model.PrayerTimetable
import com.example.app.ui.theme.TextPrimary
import java.util.Date
import kotlin.math.abs
import kotlin.random.Random

/** Sky and building colours that follow the light at each prayer. */
private class Scene(
    val sky: List<Color>,
    val far: Color,
    val near: Color,
    val window: Color,
    val light: Color,
    /** Height of the sun or moon, as a share of the screen. */
    val lightY: Float,
    val body: SkyBody = SkyBody.SUN,
    val stars: Int = 0,
    val clouds: Float = 0f
)

private enum class SkyBody { SUN, MOON, DAWN }

private val WarmWindow = Color(0xFFFFD98A)

private fun sceneFor(prayer: Prayer): Scene = when (prayer) {
    Prayer.FAJR -> Scene(
        // Before sunrise: no sun or moon, only the first light behind the mosque and the last stars.
        listOf(Color(0xFF232C6E), Color(0xFF55599F), Color(0xFFC48BA8), Color(0xFFFFD0A3)),
        Color(0xFF8468A0), Color(0xFF262A60), WarmWindow, Color(0xFFFFE9C4), 0.72f, SkyBody.DAWN, stars = 9, clouds = 0.22f
    )
    Prayer.DHUHR -> Scene(
        listOf(Color(0xFF2747C8), Color(0xFF4A78EA), Color(0xFF8DB8FA), Color(0xFFDCEBFF)),
        Color(0xFF7FA2EA), Color(0xFF23348F), Color(0xFFCFE0FF), Color(0xFFFFF6D0), 0.12f, clouds = 0.75f
    )
    Prayer.ASR -> Scene(
        listOf(Color(0xFF3A55C4), Color(0xFF7C8FDD), Color(0xFFE9BE93), Color(0xFFFFDFA6)),
        Color(0xFFA78DB0), Color(0xFF35346F), Color(0xFFFFE7B0), Color(0xFFFFEDB8), 0.40f, clouds = 0.4f
    )
    Prayer.MAGHRIB -> Scene(
        listOf(Color(0xFF2A1F63), Color(0xFF7A3A86), Color(0xFFE76B63), Color(0xFFFFB45C)),
        Color(0xFF8C3E73), Color(0xFF28184F), WarmWindow, Color(0xFFFFE0A0), 0.60f, clouds = 0.25f
    )
    Prayer.ISHA -> Scene(
        listOf(Color(0xFF0A0F33), Color(0xFF171F5C), Color(0xFF2E3A98), Color(0xFF5562CF)),
        Color(0xFF27308A), Color(0xFF0B103A), WarmWindow, Color(0xFFFFF3D6), 0.13f, SkyBody.MOON, stars = 46
    )
}

@Composable
fun PrayerAlarmScreen(prayer: PrayerTime, onStop: () -> Unit) {
    val context = LocalContext.current
    val scene = remember(prayer.prayer) { sceneFor(prayer.prayer) }
    val time = remember(prayer) {
        DateFormat.getTimeFormat(context).apply { timeZone = PrayerTimetable.timeZone() }.format(Date(prayer.atMillis))
    }
    val early = remember(prayer) { prayer.atMillis - System.currentTimeMillis() > 60_000L }
    val motion = rememberInfiniteTransition(label = "prayer")
    val glow = motion.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1_900, easing = LinearEasing), RepeatMode.Reverse), label = "glow"
    )

    Box(Modifier.fillMaxSize().mosque(scene, glow)) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.weight(0.2f))
            // "Come to prayer", as called in the adhan.
            Text("حي على الصلاة", color = Color.White.copy(alpha = 0.92f), fontSize = 26.sp, lineHeight = 40.sp)
            Spacer(Modifier.height(10.dp))
            Text(
                "Come to pray",
                color = Color.White,
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                if (early) "${prayer.prayer.label} is near" else "It’s ${prayer.prayer.label}",
                color = Color.White,
                fontSize = 46.sp,
                lineHeight = 54.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = MaterialTheme.typography.headlineLarge.fontFamily,
                textAlign = TextAlign.Center
            )
            Text(time, color = Color.White.copy(alpha = 0.92f), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.weight(0.8f))
            Button(
                onClick = onStop,
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().height(60.dp),
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = TextPrimary)
            ) {
                Text("Stop alarm", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

/** Drawn in code, so it is sharp on every screen and adds no picture to the app. */
private fun Modifier.mosque(scene: Scene, glow: State<Float>, banner: Boolean = false): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    val ground = h * if (banner) 0.93f else 0.82f
    // One unit is 1/100 of the drawing's width; tablets and landscape stop growing with the height.
    val u = minOf(w, h * if (banner) 0.98f else 0.62f) / 100f
    val cx = w * if (banner) 0.76f else 0.5f
    val sky = Brush.verticalGradient(scene.sky, endY = ground)
    val far = Path().apply {
        dome(cx - 42 * u, ground - 20 * u, 9 * u); rect(cx - 51 * u, ground - 20 * u, 18 * u, 40 * u)
        dome(cx + 42 * u, ground - 20 * u, 9 * u); rect(cx + 33 * u, ground - 20 * u, 18 * u, 40 * u)
        minaret(cx - 54 * u, ground, 52 * u, 3.2f * u)
        minaret(cx + 54 * u, ground, 52 * u, 3.2f * u)
    }
    val near = Path().apply {
        dome(cx, ground - 38 * u, 19 * u)
        rect(cx - 17 * u, ground - 39 * u, 34 * u, 8 * u)
        dome(cx - 23 * u, ground - 25 * u, 8.5f * u)
        dome(cx + 23 * u, ground - 25 * u, 8.5f * u)
        rect(cx - 33 * u, ground - 26 * u, 66 * u, 27 * u)
        rect(cx - 24 * u, ground - 32 * u, 48 * u, 8 * u)
        minaret(cx - 37 * u, ground, 74 * u, 4.4f * u)
        minaret(cx + 37 * u, ground, 74 * u, 4.4f * u)
    }
    val openings = Path().apply {
        arch(cx, ground, 13 * u, 21 * u)
        for (side in intArrayOf(-1, 1)) {
            arch(cx + side * 14.5f * u, ground - 5 * u, 6.5f * u, 12 * u)
            arch(cx + side * 25f * u, ground - 5 * u, 6.5f * u, 12 * u)
            arch(cx + side * 37f * u, ground - 47 * u, 2.4f * u, 6 * u)
        }
        for (i in -2..2) arch(cx + i * 6.4f * u, ground - 33 * u, 2.6f * u, 4.4f * u)
    }
    val light = when {
        scene.body == SkyBody.DAWN -> Offset(cx, h * scene.lightY)
        banner -> Offset(w * 0.52f, h * maxOf(scene.lightY, 0.24f))
        else -> Offset(w * 0.79f, h * scene.lightY)
    }
    val moon = if (scene.body == SkyBody.MOON) crescent(light, 7.5f * u) else null
    val random = Random(7)
    val stars = List(scene.stars) {
        Triple(Offset(random.nextFloat() * w, random.nextFloat() * h * 0.5f), random.nextFloat(), random.nextFloat())
    }
    val glowRadius = if (scene.body == SkyBody.DAWN) 85 * u else 40 * u
    val clouds = Path().apply {
        cloud(w * 0.2f, h * 0.10f, 11 * u)
        cloud(w * 0.86f, h * 0.45f, 9 * u)
        cloud(w * 0.12f, h * 0.47f, 7 * u)
    }
    val halo = Brush.radialGradient(
        0f to scene.light.copy(alpha = if (scene.body == SkyBody.DAWN) 0.8f else 0.34f),
        0.35f to scene.light.copy(alpha = if (scene.body == SkyBody.DAWN) 0.4f else 0.14f),
        1f to scene.light.copy(alpha = 0f),
        center = light, radius = glowRadius
    )
    val doorway = Offset(cx, ground - 8 * u)
    val doorGlow = Brush.radialGradient(
        0f to scene.window.copy(alpha = 0.5f), 0.4f to scene.window.copy(alpha = 0.16f), 1f to scene.window.copy(alpha = 0f),
        center = doorway, radius = 42 * u
    )
    val floor = Brush.verticalGradient(listOf(scene.near, scene.sky.first()), startY = ground, endY = h)

    onDrawBehind {
        val pulse = glow.value
        drawRect(sky)
        stars.forEach { (at, bright, phase) ->
            val twinkle = 0.35f + 0.65f * abs(phase - pulse)
            drawCircle(Color.White, (0.18f + 0.32f * bright) * u, at, alpha = twinkle)
        }
        drawCircle(halo, glowRadius, light, alpha = 0.7f + 0.3f * pulse)
        if (moon != null) drawPath(moon, scene.light)
        if (scene.body == SkyBody.SUN) drawCircle(scene.light, 7.5f * u, light)
        if (scene.clouds > 0f && !banner) drawPath(clouds, Color.White, alpha = scene.clouds)
        drawPath(far, scene.far)
        drawPath(near, scene.near)
        drawRect(floor, Offset(0f, ground), Size(w, h - ground))
        drawPath(openings, scene.window, alpha = 0.82f + 0.18f * pulse)
        drawCircle(doorGlow, 42 * u, doorway, alpha = 0.35f + 0.35f * pulse)
    }
}

/** One direction for every part, so that parts which overlap join instead of cutting holes. */
private val Solid = Path.Direction.Clockwise

private fun Path.rect(x: Float, y: Float, width: Float, height: Float) = addRect(Rect(Offset(x, y), Size(width, height)), Solid)

/** Wide mosque scene for the head of the reminder settings, with [content] on the darker left side. */
@Composable
internal fun PrayerBanner(prayer: Prayer, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val scene = remember(prayer) { sceneFor(prayer) }
    val glow = remember { mutableFloatStateOf(0.6f) }
    val shade = remember(scene) {
        Brush.horizontalGradient(0f to scene.sky.first().copy(alpha = 0.72f), 0.62f to Color.Transparent)
    }
    Box(modifier.clip(RoundedCornerShape(24.dp)).mosque(scene, glow, banner = true).background(shade), content = content)
}

/** The sky at one prayer, as a small picture. */
@Composable
internal fun PrayerSkyTile(prayer: Prayer, modifier: Modifier = Modifier) {
    val scene = remember(prayer) { sceneFor(prayer) }
    Box(
        modifier.clip(RoundedCornerShape(15.dp)).drawWithCache {
            val s = size.minDimension
            val sky = Brush.verticalGradient(scene.sky)
            val horizon = s * 0.72f
            val at = when (prayer) {
                Prayer.FAJR, Prayer.MAGHRIB -> Offset(s / 2f, horizon)
                Prayer.ASR -> Offset(s * 0.6f, s * 0.42f)
                else -> Offset(s / 2f, s / 2f)
            }
            val moon = if (scene.body == SkyBody.MOON) crescent(at, s * 0.25f) else null
            val cloud = if (prayer == Prayer.ASR) Path().apply { cloud(s * 0.42f, s * 0.5f, s * 0.27f) } else null
            onDrawBehind {
                drawRect(sky)
                when (prayer) {
                    Prayer.FAJR -> for (i in 3 downTo 1) drawCircle(scene.light, s * 0.15f * i, at, alpha = 0.32f)
                    Prayer.DHUHR -> {
                        drawCircle(scene.light, s * 0.17f, at)
                        for (i in 0 until 8) rotate(45f * i, at) {
                            drawLine(
                                scene.light, Offset(at.x, at.y - s * 0.25f), Offset(at.x, at.y - s * 0.33f),
                                s * 0.05f, StrokeCap.Round
                            )
                        }
                    }
                    Prayer.ASR -> drawCircle(scene.light, s * 0.18f, at)
                    Prayer.MAGHRIB -> drawCircle(scene.light, s * 0.23f, at)
                    Prayer.ISHA -> {
                        drawCircle(Color.White, s * 0.025f, Offset(s * 0.22f, s * 0.26f))
                        drawCircle(Color.White, s * 0.02f, Offset(s * 0.78f, s * 0.76f))
                        drawCircle(Color.White, s * 0.018f, Offset(s * 0.2f, s * 0.7f))
                    }
                }
                moon?.let { drawPath(it, scene.light) }
                cloud?.let { drawPath(it, Color.White, alpha = 0.9f) }
                if (prayer == Prayer.FAJR || prayer == Prayer.MAGHRIB) {
                    drawRect(scene.near, Offset(0f, horizon), Size(size.width, size.height - horizon))
                }
            }
        }
    )
}

private fun Path.cloud(cx: Float, cy: Float, r: Float) {
    addRoundRect(RoundRect(Rect(Offset(cx - r, cy), Size(r * 2f, r * 0.5f)), CornerRadius(r * 0.25f)), Solid)
    addOval(Rect(Offset(cx - r * 0.3f, cy), r * 0.36f), Solid)
    addOval(Rect(Offset(cx + r * 0.28f, cy + r * 0.08f), r * 0.28f), Solid)
}

/** An onion dome that stands on [baseY], with its finial. */
private fun Path.dome(cx: Float, baseY: Float, r: Float) {
    moveTo(cx - r * 0.86f, baseY + 1f)
    cubicTo(cx - r * 1.28f, baseY - r * 0.62f, cx - r * 0.62f, baseY - r * 1.06f, cx, baseY - r * 1.5f)
    cubicTo(cx + r * 0.62f, baseY - r * 1.06f, cx + r * 1.28f, baseY - r * 0.62f, cx + r * 0.86f, baseY + 1f)
    close()
    val tip = baseY - r * 1.5f
    rect(cx - r * 0.035f, tip - r * 0.34f, r * 0.07f, r * 0.42f)
    addOval(Rect(Offset(cx, tip - r * 0.1f), r * 0.08f), Solid)
    addPath(crescent(Offset(cx, tip - r * 0.44f), r * 0.14f))
}

private fun Path.minaret(cx: Float, ground: Float, height: Float, width: Float) {
    val top = ground - height
    val half = width / 2f
    rect(cx - half, top + height * 0.16f, width, height * 0.84f + 1f)
    // Two balconies.
    for (at in floatArrayOf(0.2f, 0.5f)) {
        addRoundRect(
            RoundRect(
                Rect(Offset(cx - width * 0.86f, top + height * at), Size(width * 1.72f, width * 0.42f)),
                CornerRadius(width * 0.16f)
            ),
            Solid
        )
    }
    dome(cx, top + height * 0.165f, half * 1.12f)
}

/** A pointed doorway or window that stands on [baseY]. */
private fun Path.arch(cx: Float, baseY: Float, width: Float, height: Float) {
    val half = width / 2f
    val shoulder = baseY - height * 0.58f
    moveTo(cx - half, baseY)
    lineTo(cx - half, shoulder)
    cubicTo(cx - half, shoulder - height * 0.24f, cx - half * 0.4f, baseY - height * 0.9f, cx, baseY - height)
    cubicTo(cx + half * 0.4f, baseY - height * 0.9f, cx + half, shoulder - height * 0.24f, cx + half, shoulder)
    lineTo(cx + half, baseY)
    close()
}

private fun crescent(center: Offset, r: Float): Path = Path.combine(
    PathOperation.Difference,
    Path().apply { addOval(Rect(center, r)) },
    Path().apply { addOval(Rect(center + Offset(r * 0.42f, -r * 0.2f), r * 0.86f)) }
)
