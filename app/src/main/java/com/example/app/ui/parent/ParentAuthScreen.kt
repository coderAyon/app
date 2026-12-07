package com.example.app.ui.parent

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.app.ui.components.AvatarImageCodec
import com.example.app.ui.components.CircularParentAvatar
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.components.PinEntryPanel
import com.example.app.ui.theme.CrimsonBg
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.IndigoBright
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.MidnightDeep
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@Composable
fun ParentAuthScreen(
    uiState: ParentUiState,
    onSignIn: (String, String) -> Unit,
    onRegister: (email: String, password: String, pin: String, nickname: String, avatarBase64: String) -> Unit,
    onCreatePin: (String) -> Unit,
    onVerifyPin: (String) -> Unit,
    onBackToRoles: () -> Unit,
    onSignOut: () -> Unit,
    onClearAuthError: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var email by rememberSaveable(uiState.parentEmail) { mutableStateOf(uiState.parentEmail) }
    var password by rememberSaveable(uiState.parentId, uiState.authStage) { mutableStateOf("") }
    var pin by rememberSaveable(uiState.parentId, uiState.authStage) { mutableStateOf("") }
    var nickname by rememberSaveable(uiState.parentId) { mutableStateOf("") }
    var avatarBase64 by rememberSaveable(uiState.parentId) { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var isProcessingPhoto by remember { mutableStateOf(false) }
    var photoError by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = !uiState.isAuthLoading && uiState.authStage != ParentAuthStage.AUTHENTICATED) {
        onBackToRoles()
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isProcessingPhoto = true
                photoError = null
                val encoded = AvatarImageCodec.encodePickedImageToBase64(context, uri)
                if (encoded != null) {
                    avatarBase64 = encoded
                } else {
                    photoError = "Could not load selected image."
                }
                isProcessingPhoto = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        ElectricIndigo.copy(alpha = 0.14f),
                        MidnightSlate,
                        MidnightDeep
                    )
                )
            )
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    enabled = !uiState.isAuthLoading,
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

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ElectricIndigo.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AdminPanelSettings,
                        contentDescription = null,
                        tint = IndigoSoft,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Column {
                    Text(
                        text = "Parent Mode",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "Secured by Firebase Account + 4-Digit PIN",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            when (uiState.authStage) {
                ParentAuthStage.LOGIN_OR_REGISTER -> {
                    GuardianCard {
                        PrimaryTabRow(
                            selectedTabIndex = selectedTab,
                            containerColor = MidnightSlate,
                            contentColor = TextPrimary
                        ) {
                            Tab(
                                selected = selectedTab == 0,
                                onClick = {
                                    if (selectedTab != 0) {
                                        selectedTab = 0
                                        onClearAuthError()
                                    }
                                },
                                text = { Text("Sign In", fontWeight = FontWeight.SemiBold) }
                            )
                            Tab(
                                selected = selectedTab == 1,
                                onClick = {
                                    if (selectedTab != 1) {
                                        selectedTab = 1
                                        onClearAuthError()
                                    }
                                },
                                text = { Text("Create Account", fontWeight = FontWeight.SemiBold) }
                            )
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        val fieldColors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricIndigo,
                            unfocusedBorderColor = SlateBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )

                        if (selectedTab == 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                CircularParentAvatar(
                                    nickname = nickname.ifBlank { email },
                                    avatarBase64 = avatarBase64,
                                    size = 62.dp,
                                    showEditBadge = true,
                                    onClick = if (!isProcessingPhoto && !uiState.isAuthLoading) {
                                        {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        }
                                    } else null
                                )
                                OutlinedTextField(
                                    value = nickname,
                                    onValueChange = { if (it.length <= 24) nickname = it },
                                    label = { Text("Parent Nickname") },
                                    placeholder = { Text("e.g. Ayon, Dad, Mom") },
                                    leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                                    singleLine = true,
                                    colors = fieldColors,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }

                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Parent Email") },
                            leadingIcon = { Icon(Icons.Rounded.Email, contentDescription = null) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password (6+ characters)") },
                            leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = null
                                    )
                                }
                            },
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (selectedTab == 1) {
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedTextField(
                                value = pin,
                                onValueChange = { input ->
                                    if (input.length <= 4 && input.all { it.isDigit() }) {
                                        pin = input
                                    }
                                },
                                label = { Text("4-Digit Parent PIN") },
                                leadingIcon = { Icon(Icons.Rounded.Pin, contentDescription = null) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        val displayAuthError = uiState.authError ?: photoError
                        if (!displayAuthError.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CrimsonBg.copy(alpha = 0.7f))
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = displayAuthError,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFFFCA5A5)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        Button(
                            onClick = {
                                if (selectedTab == 0) {
                                    onSignIn(email, password)
                                } else {
                                    onRegister(email, password, pin, nickname, avatarBase64)
                                }
                            },
                            enabled = !uiState.isAuthLoading && !isProcessingPhoto,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                        ) {
                            if (uiState.isAuthLoading) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text(
                                    text = if (selectedTab == 0) "Sign In to Parent Console" else "Create Parent Account",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                ParentAuthStage.CREATE_PIN -> {
                    PinEntryPanel(
                        title = "Set 4-Digit Parent PIN",
                        subtitle = "This PIN protects Parent Console access and unlocks child locks offline.",
                        errorMessage = uiState.pinError,
                        enabled = !uiState.isAuthLoading,
                        onDismiss = onSignOut,
                        onPinComplete = onCreatePin
                    )
                }

                ParentAuthStage.PIN_GATE -> {
                    GuardianCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CircularParentAvatar(
                                nickname = uiState.parentNickname.ifBlank { uiState.parentEmail },
                                avatarBase64 = uiState.parentAvatarBase64,
                                size = 54.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Welcome back, ${uiState.parentNickname.ifBlank { "Parent" }}",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = uiState.parentEmail.ifBlank { uiState.parentId },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    PinEntryPanel(
                        title = "Enter Parent PIN",
                        subtitle = "Verify your 4-digit PIN to open Parent Controls",
                        errorMessage = uiState.pinError,
                        enabled = !uiState.isAuthLoading,
                        onDismiss = onBackToRoles,
                        onPinComplete = onVerifyPin,
                        secondaryActionText = "Sign out & switch account",
                        onSecondaryAction = onSignOut
                    )
                }

                ParentAuthStage.AUTHENTICATED -> Unit
            }
        }
    }
}
