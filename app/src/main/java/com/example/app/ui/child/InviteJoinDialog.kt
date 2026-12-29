package com.example.app.ui.child

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.app.ui.components.PrimaryButton
import com.example.app.ui.components.ShieldGuardLogo
import com.example.app.ui.components.softShadow
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val BellSize = 46.dp
private val BellMargin = 12.dp
private val FlyEasing = CubicBezierEasing(0.45f, 0f, 0.2f, 1f)

/**
 * Asks before this phone joins a parent: nobody joins by only tapping a link. "Not now" flies the
 * question into the bell at the top of the screen, from where it can be opened again.
 */
@Composable
fun InviteLayer(controller: InviteController, onJoin: (String) -> Unit) {
    val invite = controller.asking
    var fromBell by remember { mutableStateOf(false) }
    var showHint by remember { mutableStateOf(false) }

    LaunchedEffect(controller.parked) {
        if (controller.parked == null) return@LaunchedEffect
        controller.refreshParked()
        delay((controller.parkedUntilMs - System.currentTimeMillis()).coerceAtLeast(0L))
        controller.refreshParked()
    }
    LaunchedEffect(showHint) {
        if (showHint) {
            delay(4_500L)
            showHint = false
        }
    }

    if (controller.parked != null && invite == null) {
        InviteBell(showHint) {
            showHint = false
            fromBell = true
            controller.openParked()
        }
    }
    if (invite != null) {
        InviteCard(
            controller = controller,
            invite = invite,
            fromBell = fromBell,
            onJoin = {
                fromBell = false
                controller.join()?.let(onJoin)
            },
            onPutAside = {
                fromBell = false
                controller.putAside()
                showHint = controller.parked != null
            }
        )
    }
}

@Composable
private fun InviteBell(showHint: Boolean, onOpen: () -> Unit) {
    val pop = remember { Animatable(0.4f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = Spring.StiffnessMediumLow)) }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(BellMargin), contentAlignment = Alignment.TopEnd) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showHint) {
                Surface(shape = RoundedCornerShape(14.dp), color = TextPrimary) {
                    Text(
                        "Your invite is kept here for 30 minutes",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White
                    )
                }
            }
            Box(Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }) {
                Surface(
                    onClick = onOpen,
                    modifier = Modifier.size(BellSize).softShadow(CircleShape),
                    shape = CircleShape,
                    color = SlateCard
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Notifications, contentDescription = "Open your invite", tint = ElectricIndigo)
                    }
                }
                Box(
                    Modifier.align(Alignment.TopEnd).offset(x = (-3).dp, y = 3.dp).size(11.dp)
                        .background(CrimsonAlert, CircleShape)
                )
            }
        }
    }
}

@Composable
private fun InviteCard(
    controller: InviteController,
    invite: InviteController.Invite,
    fromBell: Boolean,
    onJoin: () -> Unit,
    onPutAside: () -> Unit
) {
    val found = controller.preview
    val problem = found?.problem
    val name = found?.parentName.orEmpty()
    // 0 = the bell, 1 = the open question.
    val open = remember(invite.url) { Animatable(if (fromBell) 0f else 0.72f) }
    var leaving by remember(invite.url) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(invite.url) { open.animateTo(1f, tween(if (fromBell) 380 else 240, easing = FlyEasing)) }

    fun putAside() {
        if (leaving) return
        leaving = true
        scope.launch {
            // An invite that is no good has nothing to come back to.
            if (problem == null) open.animateTo(0f, tween(620, easing = FlyEasing))
            onPutAside()
        }
    }
    BackHandler { putAside() }

    val density = LocalDensity.current
    val statusBar = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f * open.value.coerceIn(0f, 1f)))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center
    ) {
        val bellX = with(density) { (maxWidth / 2 - BellMargin - BellSize / 2).toPx() }
        val bellY = with(density) { (statusBar + BellMargin + BellSize / 2 - maxHeight / 2).toPx() }
        val flying = leaving || fromBell
        Surface(
            modifier = Modifier.padding(horizontal = 26.dp).widthIn(max = 420.dp).fillMaxWidth()
                .graphicsLayer {
                    val part = open.value
                    val away = 1f - part
                    if (flying) {
                        // The card shrinks first and then rises in a curve, so the eye can follow it.
                        translationX = bellX * away * away
                        translationY = bellY * away
                        scaleX = 0.06f + 0.94f * part
                        scaleY = scaleX
                        alpha = (part * 6f).coerceIn(0f, 1f)
                    } else {
                        scaleX = 0.8f + 0.2f * part
                        scaleY = scaleX
                        alpha = part
                    }
                },
            shape = RoundedCornerShape(28.dp),
            color = SlateCard
        ) {
            Column(
                Modifier.padding(horizontal = 22.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ShieldGuardLogo(size = 54.dp)
                Text(
                    text = when {
                        problem != null -> "Invite not valid"
                        invite.relink && name.isNotBlank() -> "Link with $name again?"
                        invite.relink -> "Link this phone again?"
                        name.isNotBlank() -> "Join $name?"
                        controller.offline -> "Join this parent?"
                        else -> "You have an invite"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )
                if (found == null && !controller.offline) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = ElectricIndigo, strokeWidth = 2.dp)
                        Text("Checking who sent it...", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
                } else {
                    Text(
                        text = when {
                            problem != null -> problem
                            controller.offline -> "Could not check this invite. Connect to the internet, then try again."
                            invite.relink -> "This phone was linked before. Its permissions are still on, so one tap connects it."
                            else -> "They will be able to see app usage and set screen time and app limits on this phone."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(4.dp))
                if (problem != null) {
                    PrimaryButton(onClick = ::putAside, modifier = Modifier.fillMaxWidth().height(50.dp)) { Text("OK") }
                } else {
                    PrimaryButton(
                        onClick = { if (!leaving) onJoin() },
                        enabled = found != null || controller.offline,
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) { Text(if (invite.relink) "Link" else "Join", fontWeight = FontWeight.SemiBold) }
                    TextButton(onClick = ::putAside, modifier = Modifier.fillMaxWidth()) {
                        Text("Not now", color = TextSecondary)
                    }
                }
            }
        }
    }
}
