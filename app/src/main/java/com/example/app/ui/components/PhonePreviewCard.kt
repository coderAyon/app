package com.example.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.domain.model.PhoneCameraStyle
import com.example.app.domain.model.ResolvedPhoneProfile
import com.example.app.ui.theme.AmberTrack
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.EmeraldText
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.MidnightDeep
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextMuted
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary

@Composable
fun DevicePreviewCard(
    profile: ResolvedPhoneProfile,
    devicePhotoBase64: String,
    isOnline: Boolean,
    batteryLevel: Int,
    isSelected: Boolean,
    showSelectionHighlight: Boolean,
    modifier: Modifier = Modifier,
    protectionEnabled: Boolean = true,
    childSetupComplete: Boolean = true,
    onToggleProtection: ((Boolean) -> Unit)? = null,
    onSelect: (() -> Unit)? = null,
    onEditClick: (() -> Unit)? = null
) {
    val cardColor = SlateCard
    val effectiveProtectionOn = childSetupComplete && protectionEnabled
    val borderStroke = when {
        !effectiveProtectionOn -> BorderStroke(1.2.dp, AmberWarn.copy(alpha = 0.65f))
        showSelectionHighlight && isSelected -> BorderStroke(1.5.dp, ElectricIndigo)
        else -> BorderStroke(1.dp, SlateBorder)
    }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .then(if (onSelect != null) Modifier.clickable(onClick = onSelect) else Modifier),
        shape = RoundedCornerShape(22.dp),
        color = cardColor,
        shadowElevation = 2.dp,
        border = borderStroke
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                PhoneMiniatureThumbnail(
                    profile = profile,
                    photoBase64 = devicePhotoBase64,
                    isOnline = isOnline,
                    showOnlineDot = true,
                    width = 76.dp,
                    height = 88.dp
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .then(
                                    if (onEditClick != null) {
                                        Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(onClick = onEditClick)
                                            .padding(vertical = 1.dp)
                                    } else {
                                        Modifier
                                    }
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = profile.displayTitle,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (onEditClick != null) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "Rename device",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        val showLiveStatusBadge = effectiveProtectionOn && (batteryLevel >= 0 || isOnline)
                        if (showLiveStatusBadge) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (isOnline) EmeraldBg else MidnightDeep
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(if (isOnline) EmeraldSafe else TextMuted)
                                    )
                                    Text(
                                        text = when {
                                            batteryLevel >= 0 -> "$batteryLevel%"
                                            isOnline -> "Live"
                                            else -> "Offline"
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = when {
                                            batteryLevel in 0..15 -> CrimsonAlert
                                            isOnline -> EmeraldText
                                            else -> TextSecondary
                                        }
                                    )
                                }
                            }
                        } else if (!effectiveProtectionOn) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = AmberWarn.copy(alpha = 0.14f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(AmberWarn)
                                    )
                                    Text(
                                        text = if (!childSetupComplete) "Setup" else "Paused",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AmberWarn
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    val cleanHardwareSummary = buildList {
                        val modelLabel = profile.modelName.takeIf {
                            it.isNotBlank() && !it.equals(profile.productName, ignoreCase = true)
                        } ?: profile.productName
                        if (modelLabel.isNotBlank()) add(modelLabel)
                        if (profile.androidVersionLabel.isNotBlank()) add(profile.androidVersionLabel)
                        if (profile.shortShieldId.isNotBlank()) add(profile.shortShieldId)
                    }.joinToString(" • ")
                    if (cleanHardwareSummary.isNotBlank()) {
                        Text(
                            text = cleanHardwareSummary,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (!childSetupComplete || onToggleProtection != null) {
                HorizontalDivider(
                    color = SlateBorder.copy(alpha = 0.4f),
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                val rowCanToggle = childSetupComplete && onToggleProtection != null
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (rowCanToggle) {
                                Modifier.clickable { onToggleProtection!!(!protectionEnabled) }
                            } else {
                                Modifier
                            }
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        !childSetupComplete -> AmberWarn
                                        protectionEnabled -> EmeraldSafe
                                        else -> AmberWarn
                                    }
                                )
                        )
                        Column {
                            Text(
                                text = when {
                                    !childSetupComplete -> "Allow permission from child"
                                    protectionEnabled -> "Protection ON"
                                    else -> "Protection Paused"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (effectiveProtectionOn) EmeraldText else AmberWarn
                            )
                            Text(
                                text = when {
                                    !childSetupComplete -> "Grant permissions & slide on child"
                                    protectionEnabled -> "Active"
                                    else -> "Linked • guards paused"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (onToggleProtection != null) {
                        Switch(
                            checked = effectiveProtectionOn,
                            enabled = childSetupComplete,
                            onCheckedChange = onToggleProtection,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = EmeraldSafe,
                                uncheckedThumbColor = Color.White,
                                uncheckedTrackColor = AmberTrack.copy(alpha = 0.35f),
                                uncheckedBorderColor = AmberWarn.copy(alpha = 0.45f),
                                disabledCheckedThumbColor = Color.White,
                                disabledUncheckedThumbColor = Color.White,
                                disabledUncheckedTrackColor = AmberTrack.copy(alpha = 0.22f),
                                disabledUncheckedBorderColor = AmberWarn.copy(alpha = 0.35f)
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PhoneMiniatureThumbnail(
    profile: ResolvedPhoneProfile,
    photoBase64: String,
    modifier: Modifier = Modifier,
    isOnline: Boolean = false,
    showOnlineDot: Boolean = false,
    width: Dp = 76.dp,
    height: Dp = 88.dp
) {
    val customBitmap = rememberDecodedBase64Bitmap(photoBase64)

    Box(
        modifier = modifier.size(width = width, height = height),
        contentAlignment = Alignment.Center
    ) {
        if (customBitmap != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = width * 0.08f, vertical = height * 0.03f)
                    .clip(RoundedCornerShape((width.value * 0.16f).dp))
                    .background(Color(0xFF0A0D14))
                    .border(
                        width = if (width >= 48.dp) 1.5.dp else 1.dp,
                        color = Color(0xFF475569),
                        shape = RoundedCornerShape((width.value * 0.16f).dp)
                    )
            ) {
                Image(
                    bitmap = customBitmap,
                    contentDescription = profile.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                // Tiny punch-hole cutout to preserve the real smartphone frame feel
                if (width >= 40.dp) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 4.dp)
                            .size(width * 0.09f)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.85f))
                    )
                }
            }
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawDualAnglePhone(profile)
            }
        }

        if (showOnlineDot) {
            val dotSize = (width * 0.14f).coerceIn(7.dp, 11.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(1.dp)
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(if (isOnline) EmeraldSafe else TextMuted)
                    .border(1.5.dp, SlateCard, CircleShape)
            )
        }
    }
}

@Composable
fun HeroPhoneIllustration(
    profile: ResolvedPhoneProfile,
    photoBase64: String,
    isOnline: Boolean,
    modifier: Modifier = Modifier
) {
    val customBitmap = rememberDecodedBase64Bitmap(photoBase64)
    val palette = profile.finishPalette

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(112.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val baseCy = size.height * 0.80f
            // Concentric wave halos like the reference Overview hero
            listOf(
                Triple(size.width * 0.64f, 36.dp.toPx(), Color(0xFFD6E0FF).copy(alpha = 0.42f)),
                Triple(size.width * 0.46f, 26.dp.toPx(), Color(0xFFBAC8FF).copy(alpha = 0.48f)),
                Triple(size.width * 0.30f, 16.dp.toPx(), Color(0xFF94A8FF).copy(alpha = 0.36f))
            ).forEach { (w, h, color) ->
                drawOval(
                    color = color,
                    topLeft = Offset(cx - w / 2f, baseCy - h / 2f),
                    size = Size(w, h),
                    style = Stroke(width = 1.4.dp.toPx())
                )
            }
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF7484FF).copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(cx, baseCy),
                    radius = size.width * 0.25f
                ),
                topLeft = Offset(cx - size.width * 0.25f, baseCy - 18.dp.toPx()),
                size = Size(size.width * 0.5f, 36.dp.toPx())
            )
        }

        val frameW = 54.dp
        val frameH = 96.dp
        Surface(
            modifier = Modifier.size(width = frameW, height = frameH),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF1E293B),
            shadowElevation = 8.dp,
            border = BorderStroke(2.dp, Color(0xFF94A3B8).copy(alpha = 0.6f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp)
                    .clip(RoundedCornerShape(11.dp))
            ) {
                if (customBitmap != null) {
                    Image(
                        bitmap = customBitmap,
                        contentDescription = profile.displayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        Color(palette.screenTopHex),
                                        Color(palette.screenMidHex),
                                        Color(palette.screenBottomHex)
                                    )
                                )
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = 0.45f),
                                            Color.Transparent
                                        ),
                                        radius = 120f
                                    )
                                )
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 5.dp)
                        .size(width = 14.dp, height = 3.5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF0F172A).copy(alpha = 0.72f))
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isOnline) EmeraldSafe else TextMuted)
                        .border(1.dp, Color.White, CircleShape)
                )
            }
        }
    }
}

private fun DrawScope.drawDualAnglePhone(profile: ResolvedPhoneProfile) {
    val w = size.width
    val h = size.height
    val palette = profile.finishPalette

    // Back panel peeking on left side
    val backLeft = w * 0.04f
    val backTop = h * 0.05f
    val backW = w * 0.56f
    val backH = h * 0.90f
    val backRadius = w * 0.10f

    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(palette.backTopHex), Color(palette.backBottomHex)),
            start = Offset(backLeft, backTop),
            end = Offset(backLeft + backW, backTop + backH)
        ),
        topLeft = Offset(backLeft, backTop),
        size = Size(backW, backH),
        cornerRadius = CornerRadius(backRadius, backRadius)
    )

    drawRoundRect(
        color = Color.White.copy(alpha = 0.35f),
        topLeft = Offset(backLeft, backTop),
        size = Size(backW, backH),
        cornerRadius = CornerRadius(backRadius, backRadius),
        style = Stroke(width = (w * 0.016f).coerceAtLeast(1f))
    )

    drawCameraModule(
        style = profile.cameraStyle,
        backLeft = backLeft,
        backTop = backTop,
        backW = backW,
        backH = backH
    )

    // Front phone body overlapping on the right
    val frontLeft = w * 0.34f
    val frontTop = h * 0.02f
    val frontW = w * 0.62f
    val frontH = h * 0.94f
    val frontRadius = w * 0.11f

    // Soft shadow between back panel and front frame
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.45f),
        topLeft = Offset(frontLeft - w * 0.02f, frontTop + h * 0.01f),
        size = Size(frontW, frontH),
        cornerRadius = CornerRadius(frontRadius, frontRadius)
    )

    // Outer thin bezel
    drawRoundRect(
        color = Color(0xFF0D1017),
        topLeft = Offset(frontLeft, frontTop),
        size = Size(frontW, frontH),
        cornerRadius = CornerRadius(frontRadius, frontRadius)
    )
    drawRoundRect(
        color = Color(0xFF64748B).copy(alpha = 0.45f),
        topLeft = Offset(frontLeft, frontTop),
        size = Size(frontW, frontH),
        cornerRadius = CornerRadius(frontRadius, frontRadius),
        style = Stroke(width = (w * 0.014f).coerceAtLeast(0.8f))
    )

    val bezel = (w * 0.032f).coerceAtLeast(1.5f)
    val screenLeft = frontLeft + bezel
    val screenTop = frontTop + bezel
    val screenW = frontW - bezel * 2f
    val screenH = frontH - bezel * 2f
    if (w <= 0f || h <= 0f || screenW <= 1f || screenH <= 1f) return
    val screenRadius = (frontRadius - bezel * 0.7f).coerceAtLeast(2f)

    val screenPath = androidx.compose.ui.graphics.Path().apply {
        addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                left = screenLeft,
                top = screenTop,
                right = screenLeft + screenW,
                bottom = screenTop + screenH,
                cornerRadius = CornerRadius(screenRadius, screenRadius)
            )
        )
    }

    clipPath(screenPath) {
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(palette.screenTopHex),
                    Color(palette.screenMidHex),
                    Color(palette.screenBottomHex)
                ),
                start = Offset(screenLeft, screenTop),
                end = Offset(screenLeft + screenW, screenTop + screenH)
            ),
            topLeft = Offset(screenLeft, screenTop),
            size = Size(screenW, screenH)
        )

        // Translucent luminous orbs mirroring the One UI A36 wallpaper look
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.42f), Color.Transparent),
                center = Offset(screenLeft + screenW * 0.25f, screenTop + screenH * 0.28f),
                radius = screenW * 0.62f
            ),
            center = Offset(screenLeft + screenW * 0.25f, screenTop + screenH * 0.28f),
            radius = screenW * 0.62f
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF34D399).copy(alpha = 0.35f), Color.Transparent),
                center = Offset(screenLeft + screenW * 0.78f, screenTop + screenH * 0.68f),
                radius = screenW * 0.58f
            ),
            center = Offset(screenLeft + screenW * 0.78f, screenTop + screenH * 0.68f),
            radius = screenW * 0.58f
        )
    }

    // Front punch-hole camera dot
    drawCircle(
        color = Color(0xFF0A0D14),
        radius = (w * 0.021f).coerceAtLeast(1.1f),
        center = Offset(screenLeft + screenW * 0.5f, screenTop + screenH * 0.055f)
    )
}

private fun DrawScope.drawCameraModule(
    style: PhoneCameraStyle,
    backLeft: Float,
    backTop: Float,
    backW: Float,
    backH: Float
) {
    when (style) {
        PhoneCameraStyle.SAMSUNG_PILL -> {
            val pillLeft = backLeft + backW * 0.12f
            val pillTop = backTop + backH * 0.08f
            val pillW = backW * 0.24f
            val pillH = backH * 0.34f
            drawRoundRect(
                color = Color(0xFF151820),
                topLeft = Offset(pillLeft, pillTop),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(pillW / 2f, pillW / 2f)
            )
            val lensRadius = pillW * 0.28f
            val cx = pillLeft + pillW / 2f
            for (i in 0 until 3) {
                val cy = pillTop + pillH * (0.20f + i * 0.30f)
                drawLensDot(cx, cy, lensRadius)
            }
            // Tiny LED flash beside pill
            drawCircle(
                color = Color(0xFFFFF3C4),
                radius = lensRadius * 0.45f,
                center = Offset(pillLeft + pillW + backW * 0.09f, pillTop + pillH * 0.42f)
            )
        }

        PhoneCameraStyle.SAMSUNG_ULTRA -> {
            val cx = backLeft + backW * 0.24f
            val lensRadius = backW * 0.085f
            for (i in 0 until 3) {
                val cy = backTop + backH * (0.14f + i * 0.11f)
                drawLensDot(cx, cy, lensRadius)
            }
            drawCircle(
                color = Color(0xFFFFF3C4),
                radius = lensRadius * 0.45f,
                center = Offset(cx + backW * 0.16f, backTop + backH * 0.25f)
            )
        }

        PhoneCameraStyle.XIAOMI_DUAL -> {
            val pillLeft = backLeft + backW * 0.11f
            val pillTop = backTop + backH * 0.08f
            val pillW = backW * 0.20f
            val pillH = backH * 0.26f
            drawRoundRect(
                color = Color(0xFF151820),
                topLeft = Offset(pillLeft, pillTop),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(pillW / 2f, pillW / 2f)
            )
            val cx = pillLeft + pillW / 2f
            val lensRadius = pillW * 0.30f
            drawLensDot(cx, pillTop + pillH * 0.24f, lensRadius)
            drawCircle(
                color = Color(0xFFFFE082),
                radius = lensRadius * 0.38f,
                center = Offset(cx, pillTop + pillH * 0.50f)
            )
            drawLensDot(cx, pillTop + pillH * 0.76f, lensRadius)

            // Signature rear circular fingerprint sensor
            drawCircle(
                color = Color.Black.copy(alpha = 0.16f),
                radius = backW * 0.095f,
                center = Offset(backLeft + backW * 0.48f, backTop + backH * 0.32f),
                style = Stroke(width = (backW * 0.03f).coerceAtLeast(1f))
            )
        }

        PhoneCameraStyle.REDMI_SQUARE -> {
            val boxLeft = backLeft + backW * 0.11f
            val boxTop = backTop + backH * 0.08f
            val boxSize = backW * 0.34f
            drawRoundRect(
                color = Color(0xFF171B24),
                topLeft = Offset(boxLeft, boxTop),
                size = Size(boxSize, boxSize),
                cornerRadius = CornerRadius(boxSize * 0.24f, boxSize * 0.24f)
            )
            val r = boxSize * 0.15f
            drawLensDot(boxLeft + boxSize * 0.30f, boxTop + boxSize * 0.32f, r)
            drawLensDot(boxLeft + boxSize * 0.70f, boxTop + boxSize * 0.32f, r)
            drawLensDot(boxLeft + boxSize * 0.30f, boxTop + boxSize * 0.68f, r)
            drawCircle(
                color = Color(0xFFFFF3C4),
                radius = r * 0.48f,
                center = Offset(boxLeft + boxSize * 0.70f, boxTop + boxSize * 0.68f)
            )
        }

        PhoneCameraStyle.PIXEL_VISOR -> {
            val visorTop = backTop + backH * 0.13f
            val visorH = backH * 0.13f
            drawRoundRect(
                color = Color(0xFF151820),
                topLeft = Offset(backLeft + backW * 0.04f, visorTop),
                size = Size(backW * 0.92f, visorH),
                cornerRadius = CornerRadius(visorH * 0.3f, visorH * 0.3f)
            )
            val cy = visorTop + visorH / 2f
            val r = visorH * 0.26f
            drawLensDot(backLeft + backW * 0.25f, cy, r)
            drawLensDot(backLeft + backW * 0.46f, cy, r)
        }

        PhoneCameraStyle.CIRCLE_HALO -> {
            val cx = backLeft + backW * 0.48f
            val cy = backTop + backH * 0.24f
            val haloR = backW * 0.24f
            drawCircle(
                color = Color(0xFF151820),
                radius = haloR,
                center = Offset(cx, cy)
            )
            val lensR = haloR * 0.28f
            drawLensDot(cx - haloR * 0.34f, cy - haloR * 0.22f, lensR)
            drawLensDot(cx + haloR * 0.34f, cy - haloR * 0.22f, lensR)
            drawLensDot(cx - haloR * 0.34f, cy + haloR * 0.32f, lensR)
            drawCircle(
                color = Color(0xFFFFF3C4),
                radius = lensR * 0.48f,
                center = Offset(cx + haloR * 0.34f, cy + haloR * 0.32f)
            )
        }

        PhoneCameraStyle.MODERN_DUAL -> {
            val pillLeft = backLeft + backW * 0.12f
            val pillTop = backTop + backH * 0.08f
            val pillW = backW * 0.22f
            val pillH = backH * 0.24f
            drawRoundRect(
                color = Color(0xFF151820),
                topLeft = Offset(pillLeft, pillTop),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(pillW * 0.38f, pillW * 0.38f)
            )
            val cx = pillLeft + pillW / 2f
            val r = pillW * 0.28f
            drawLensDot(cx, pillTop + pillH * 0.28f, r)
            drawLensDot(cx, pillTop + pillH * 0.72f, r)
        }
    }
}

private fun DrawScope.drawLensDot(cx: Float, cy: Float, radius: Float) {
    drawCircle(
        color = Color(0xFF334155),
        radius = radius,
        center = Offset(cx, cy)
    )
    drawCircle(
        color = Color(0xFF06080D),
        radius = radius * 0.72f,
        center = Offset(cx, cy)
    )
    drawCircle(
        color = Color(0xFF93C5FD).copy(alpha = 0.45f),
        radius = radius * 0.25f,
        center = Offset(cx - radius * 0.22f, cy - radius * 0.22f)
    )
}
