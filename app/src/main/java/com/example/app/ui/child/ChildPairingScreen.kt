package com.example.app.ui.child

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.domain.model.PairingPayloadParser
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.CrimsonBg
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.MidnightDeep
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import com.example.app.ui.components.lockBackdrop
import com.example.app.ui.components.ShieldGuardLogo

@Composable
private fun LinkingPage() {
    Box(Modifier.fillMaxSize().lockBackdrop(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ShieldGuardLogo(size = 72.dp)
            Text(
                "Linking this phone...",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            CircularProgressIndicator(Modifier.size(28.dp), color = ElectricIndigo, strokeWidth = 3.dp)
        }
    }
}

@Composable
fun ChildPairingScreen(
    uiState: ChildUiState,
    initialInviteUrl: String = "",
    inviteEventSeq: Long = 0L,
    onPairSubmitted: (String) -> Unit,
    onBackToRoles: () -> Unit
) {
    val context = LocalContext.current
    var pairingCode by rememberSaveable { mutableStateOf("") }
    var inviteUrl by rememberSaveable { mutableStateOf(initialInviteUrl) }
    var showFullScannerDialog by rememberSaveable { mutableStateOf(false) }
    var hasCheckedClipboard by rememberSaveable { mutableStateOf(false) }
    var autoDetectedFromClipboard by rememberSaveable { mutableStateOf(false) }
    var lastAutoSubmittedSeq by rememberSaveable { mutableStateOf(0L) }
    LaunchedEffect(initialInviteUrl, inviteEventSeq) {
        if (initialInviteUrl.isNotBlank()) {
            hasCheckedClipboard = true
            inviteUrl = initialInviteUrl
            pairingCode = ""
            autoDetectedFromClipboard = false
            if (inviteEventSeq > 0L &&
                inviteEventSeq != lastAutoSubmittedSeq &&
                PairingPayloadParser.extractPairingCode(initialInviteUrl) != null &&
                !uiState.isPairingLoading
            ) {
                lastAutoSubmittedSeq = inviteEventSeq
                onPairSubmitted(initialInviteUrl.trim())
            }
        } else if (!hasCheckedClipboard) {
            hasCheckedClipboard = true
            if (inviteUrl.isBlank() && pairingCode.isBlank()) {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clip = cm?.primaryClip
                val pasted = if (clip != null && clip.itemCount > 0) {
                    clip.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                } else {
                    ""
                }
                val detected = PairingPayloadParser.extractVerifiedInviteUrl(pasted)
                if (detected != null) {
                    inviteUrl = detected
                    autoDetectedFromClipboard = true
                }
            }
        }
    }

    // The question was already answered with Join or Link, so there is no form to fill in, unless it fails.
    if (inviteEventSeq > 0L && uiState.pairingError.isNullOrBlank() &&
        ((initialInviteUrl.isNotBlank() && inviteEventSeq != lastAutoSubmittedSeq) ||
            (inviteEventSeq == lastAutoSubmittedSeq && uiState.isPairingLoading))
    ) {
        LinkingPage()
        return
    }

    val urlExtractedCode = PairingPayloadParser.extractPairingCode(inviteUrl)
    val effectivePayload = when {
        pairingCode.length == 6 -> pairingCode
        urlExtractedCode != null -> inviteUrl.trim()
        else -> ""
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(EmeraldSafe.copy(alpha = 0.14f), MidnightSlate, MidnightDeep)
                )
            )
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    enabled = !uiState.isPairingLoading,
                    onClick = onBackToRoles
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = TextPrimary
                    )
                }
                Text("Switch Role", style = MaterialTheme.typography.titleMedium)
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(EmeraldSafe.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCodeScanner,
                        contentDescription = null,
                        tint = EmeraldSafe,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Column {
                    Text(
                        text = "Child Mode Setup",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "Step 1 of 2 • Scan Parent QR or enter 6-digit code",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            GuardianCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Scan Parent QR",
                        style = MaterialTheme.typography.titleMedium
                    )
                    TextButton(onClick = { showFullScannerDialog = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Fullscreen,
                            contentDescription = null,
                            tint = EmeraldSafe,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Full View", color = EmeraldSafe)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                if (!showFullScannerDialog) {
                    BuiltInQrScannerView(
                        onQrScanned = { scanned -> onPairSubmitted(scanned) },
                        height = 240.dp,
                        isPaused = uiState.isPairingLoading,
                        resetKey = uiState.pairingAttemptSeq,
                        autoRequestPermission = false
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Full-screen scanner open...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f), color = SlateBorder)
                    Text("OR CODE / INVITE URL", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    HorizontalDivider(modifier = Modifier.weight(1f), color = SlateBorder)
                }

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = inviteUrl,
                    onValueChange = { raw ->
                        inviteUrl = raw
                        autoDetectedFromClipboard = false
                        if (PairingPayloadParser.extractPairingCode(raw) != null) {
                            pairingCode = ""
                        }
                    },
                    label = { Text("Invite URL (from Parent)") },
                    placeholder = { Text("https://coderayon.github.io/app/pair?code=...") },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (inviteUrl.isNotBlank()) {
                                IconButton(onClick = {
                                    inviteUrl = ""
                                    autoDetectedFromClipboard = false
                                }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear Invite URL",
                                        tint = TextSecondary
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    val clip = cm?.primaryClip
                                    val pasted = if (clip != null && clip.itemCount > 0) {
                                        clip.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                    } else {
                                        ""
                                    }
                                    if (pasted.isNotBlank()) {
                                        inviteUrl = pasted.trim()
                                        autoDetectedFromClipboard = false
                                        if (PairingPayloadParser.extractPairingCode(inviteUrl) != null) {
                                            pairingCode = ""
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentPaste,
                                    contentDescription = "Paste Invite URL",
                                    tint = EmeraldSafe
                                )
                            }
                        }
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmeraldSafe,
                        unfocusedBorderColor = SlateBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                if (inviteUrl.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (urlExtractedCode != null) {
                            if (autoDetectedFromClipboard) {
                                "Invite link detected from browser • Code $urlExtractedCode"
                            } else {
                                "Valid invite link • Code $urlExtractedCode"
                            }
                        } else {
                            "Invite URL must include ?code=123456"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (urlExtractedCode != null) EmeraldSafe else AmberWarn
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = pairingCode,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(6)
                        pairingCode = digits
                        if (digits.isNotEmpty() && inviteUrl.isNotBlank()) {
                            inviteUrl = ""
                        }
                    },
                    label = { Text("Or 6-Digit Pairing Code") },
                    placeholder = { Text("e.g. 482910") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineMedium.copy(
                        letterSpacing = 4.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmeraldSafe,
                        unfocusedBorderColor = SlateBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                if (!uiState.pairingError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CrimsonBg.copy(alpha = 0.75f))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = uiState.pairingError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CrimsonAlert
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = { onPairSubmitted(effectivePayload) },
                    enabled = effectivePayload.isNotBlank() && !uiState.isPairingLoading,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldSafe, contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    if (uiState.isPairingLoading) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Rounded.Link, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (pairingCode.length == 6) "Bind Child Device with Code" else if (urlExtractedCode != null) "Bind Device via Invite URL" else "Bind Child Device with Code",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    if (showFullScannerDialog) {
        QrScannerDialog(
            onQrScanned = { scanned ->
                showFullScannerDialog = false
                onPairSubmitted(scanned)
            },
            onDismiss = { showFullScannerDialog = false }
        )
    }
}
