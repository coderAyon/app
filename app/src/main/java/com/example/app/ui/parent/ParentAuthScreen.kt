package com.example.app.ui.parent

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.SavedParentAccount
import com.example.app.ui.components.AvatarImageCodec
import com.example.app.ui.components.CircularParentAvatar
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.components.PinEntryPanel
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.CrimsonBg
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.IndigoBright
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.MidnightDeep
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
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
    onBiometricVerified: () -> Unit = {},
    onBiometricError: (String) -> Unit = {},
    onResetPinWithPassword: (email: String, password: String, newPin: String, onCompleted: () -> Unit) -> Unit = { _, _, _, _ -> },
    onResetPinWithFingerprint: (newPin: String, onCompleted: () -> Unit) -> Unit = { _, _ -> },
    onSendPasswordResetEmail: (email: String) -> Unit = {},
    onClearPinError: () -> Unit = {},
    onClearPinResetError: () -> Unit = {},
    onBackToRoles: () -> Unit,
    onSignOut: () -> Unit,
    onSwitchAccount: () -> Unit = onSignOut,
    onContinueSavedAccount: (SavedParentAccount) -> Unit = {},
    onRemoveSavedAccount: (String) -> Unit = {},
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
    var showManualAuthForm by rememberSaveable { mutableStateOf(false) }
    var isProcessingPhoto by remember { mutableStateOf(false) }
    var photoError by remember { mutableStateOf<String?>(null) }

    val hasSavedAccounts = uiState.authStage == ParentAuthStage.LOGIN_OR_REGISTER &&
        uiState.savedParentAccounts.isNotEmpty()
    val showingSavedAccounts = hasSavedAccounts && !showManualAuthForm

    LaunchedEffect(uiState.authStage) {
        if (uiState.authStage != ParentAuthStage.LOGIN_OR_REGISTER) {
            showManualAuthForm = false
        }
    }

    LaunchedEffect(uiState.prefillSignInSeq) {
        if (uiState.prefillSignInSeq > 0L) {
            uiState.prefillSignInEmail?.takeIf { it.isNotBlank() }?.let { email = it }
            password = ""
            selectedTab = 0
            showManualAuthForm = true
        }
    }

    val isPinGateLocked = uiState.authStage == ParentAuthStage.PIN_GATE &&
        (uiState.pinLockoutRemainingSeconds > 0 || uiState.requiresBiometricUnlock)

    BackHandler(
        enabled = !uiState.isAuthLoading &&
            !uiState.isPinUnlockAnimating &&
            !isPinGateLocked &&
            uiState.authStage != ParentAuthStage.AUTHENTICATED
    ) {
        if (hasSavedAccounts && showManualAuthForm) {
            onClearAuthError()
            showManualAuthForm = false
        } else {
            onBackToRoles()
        }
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

    val isPinGate = uiState.authStage == ParentAuthStage.PIN_GATE

    BoxWithConstraints(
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
        val useFixedPinGateLayout = isPinGate && maxHeight >= 710.dp
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .then(
                    if (useFixedPinGateLayout) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    }
                )
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.Top
        ) {
            if (!isPinGate) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        enabled = !uiState.isAuthLoading && !uiState.isPinUnlockAnimating,
                        onClick = onBackToRoles
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = TextPrimary
                        )
                    }
                    Text(
                        text = "Switch Role",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(ElectricIndigo.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AdminPanelSettings,
                            contentDescription = null,
                            tint = IndigoSoft,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Parent Mode",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = "Secured by Firebase Account + 4-Digit PIN",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            when (uiState.authStage) {
                ParentAuthStage.LOGIN_OR_REGISTER -> {
                    if (showingSavedAccounts) {
                        SavedParentAccountsChooser(
                            accounts = uiState.savedParentAccounts,
                            isAuthLoading = uiState.isAuthLoading,
                            continuingAccountUid = uiState.continuingAccountUid,
                            authError = uiState.authError,
                            onContinueAccount = { account ->
                                onClearAuthError()
                                onContinueSavedAccount(account)
                            },
                            onRemoveAccount = { uidOrEmail ->
                                onClearAuthError()
                                onRemoveSavedAccount(uidOrEmail)
                            },
                            onUseAnotherAccount = {
                                onClearAuthError()
                                email = ""
                                password = ""
                                selectedTab = 0
                                showManualAuthForm = true
                            }
                        )
                    } else {
                        if (hasSavedAccounts) {
                            TextButton(
                                onClick = {
                                    onClearAuthError()
                                    showManualAuthForm = false
                                },
                                enabled = !uiState.isAuthLoading,
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = null,
                                    tint = IndigoSoft,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(
                                    text = "Back to saved accounts",
                                    color = IndigoSoft,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                        }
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

                        if (selectedTab == 0) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(
                                    onClick = {
                                        onClearAuthError()
                                        onSendPasswordResetEmail(email)
                                    },
                                    enabled = !uiState.isAuthLoading && !uiState.isSendingResetEmail,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    if (uiState.isSendingResetEmail) {
                                        CircularProgressIndicator(
                                            color = IndigoSoft,
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.size(6.dp))
                                    }
                                    Text(
                                        text = "Forgot Password? Send Reset Email",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = IndigoSoft,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            if (!uiState.resetEmailMessage.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(EmeraldBg.copy(alpha = 0.7f))
                                        .padding(12.dp)
                                ) {
                                    Text(
                                        text = uiState.resetEmailMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = EmeraldSafe
                                    )
                                }
                            }
                        }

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
                                    color = CrimsonAlert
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
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo, contentColor = Color.White),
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
                }

                ParentAuthStage.CREATE_PIN -> {
                    var firstCreatePin by rememberSaveable { mutableStateOf<String?>(null) }
                    var createMismatchError by remember { mutableStateOf<String?>(null) }
                    val confirmingCreatePin = firstCreatePin != null
                    key(confirmingCreatePin) {
                        PinEntryPanel(
                            title = if (confirmingCreatePin) "Confirm Parent PIN" else "Set 4-Digit Parent PIN",
                            subtitle = if (confirmingCreatePin) "Re-enter the same 4 digits to confirm." else "Enter 4 digits, then slide below to continue.",
                            errorMessage = createMismatchError ?: uiState.pinError,
                            enabled = !uiState.isAuthLoading,
                            onDismiss = if (confirmingCreatePin) ({
                                firstCreatePin = null
                                createMismatchError = null
                                onClearPinError()
                            }) else onSignOut,
                            requireManualSubmit = true,
                            onPinInputChanged = {
                                createMismatchError = null
                                onClearPinError()
                            },
                            submitButtonText = if (confirmingCreatePin) "Slide to Save PIN" else "Slide to Continue",
                            onPinComplete = { entered ->
                                val pendingFirst = firstCreatePin
                                if (pendingFirst == null) {
                                    firstCreatePin = entered
                                    createMismatchError = null
                                    onClearPinError()
                                } else if (pendingFirst != entered) {
                                    firstCreatePin = null
                                    createMismatchError = "PINs did not match. Enter your new PIN again."
                                } else {
                                    onCreatePin(entered)
                                }
                            }
                        )
                    }
                }

                ParentAuthStage.PIN_GATE -> {
                    var showForgotPinDialog by rememberSaveable { mutableStateOf(false) }
                    val gateInteractive = !uiState.isAuthLoading && !uiState.isPinUnlockAnimating
                    val canEnterPin = gateInteractive &&
                        uiState.pinLockoutRemainingSeconds <= 0 &&
                        !uiState.requiresBiometricUnlock
                    val credentialConfirmLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.StartActivityForResult()
                    ) { result ->
                        if (result.resultCode == Activity.RESULT_OK) {
                            onBiometricVerified()
                        } else {
                            onBiometricError("Fingerprint verification cancelled. Tap Verify Fingerprint to try again.")
                        }
                    }
                    val launchBiometricPrompt = {
                        BiometricAuthHelper.authenticateDeviceFingerprint(
                            context = context,
                            onSuccess = onBiometricVerified,
                            onError = onBiometricError,
                            onFallbackCredentialIntent = { credentialIntent ->
                                runCatching {
                                    credentialConfirmLauncher.launch(credentialIntent)
                                }.onFailure {
                                    onBiometricError("Unable to open device verification prompt.")
                                }
                            }
                        )
                    }
                    LaunchedEffect(uiState.requiresBiometricUnlock, uiState.parentId) {
                        if (uiState.requiresBiometricUnlock && gateInteractive) {
                            launchBiometricPrompt()
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            enabled = gateInteractive && !isPinGateLocked,
                            onClick = onBackToRoles
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = TextPrimary
                            )
                        }
                        Text(
                            text = "Parent Mode",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = SlateCard,
                        border = BorderStroke(1.dp, SlateBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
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
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = uiState.parentEmail.ifBlank { uiState.parentId },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                onClick = onSwitchAccount,
                                enabled = gateInteractive && !isPinGateLocked,
                                shape = RoundedCornerShape(10.dp),
                                color = MidnightSlate,
                                border = BorderStroke(1.dp, SlateBorder),
                                modifier = Modifier.alpha(if (gateInteractive && !isPinGateLocked) 1f else 0.5f)
                            ) {
                                Text(
                                    text = "Switch",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = IndigoSoft,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (uiState.requiresBiometricUnlock) {
                        GuardianCard(
                            borderColor = ElectricIndigo.copy(alpha = 0.6f),
                            modifier = if (useFixedPinGateLayout) Modifier.weight(1f) else Modifier
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Surface(
                                    shape = androidx.compose.foundation.shape.CircleShape,
                                    color = ElectricIndigo.copy(alpha = 0.16f),
                                    border = BorderStroke(1.5.dp, IndigoSoft.copy(alpha = 0.6f)),
                                    modifier = Modifier.size(72.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Fingerprint,
                                            contentDescription = "Device Fingerprint",
                                            tint = IndigoSoft,
                                            modifier = Modifier.size(40.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "Fingerprint Verification Required",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "PIN attempts locked after repeated failures. Verify your device fingerprint to unlock Parent Mode.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                                if (!uiState.pinError.isNullOrBlank()) {
                                    Text(
                                        text = uiState.pinError,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CrimsonAlert,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Button(
                                    onClick = { launchBiometricPrompt() },
                                    enabled = gateInteractive,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Fingerprint,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text("Verify Fingerprint", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        PinEntryPanel(
                            title = "Enter Parent PIN",
                            subtitle = if (uiState.pinLockoutRemainingSeconds > 0) {
                                "Security cooldown active"
                            } else {
                                "4-digit security code"
                            },
                            errorMessage = uiState.pinError,
                            modifier = if (useFixedPinGateLayout) Modifier.weight(1f) else Modifier,
                            enabled = canEnterPin,
                            onPinInputChanged = onClearPinError,
                            onPinComplete = onVerifyPin,
                            requireManualSubmit = true,
                            isUnlocked = uiState.isPinUnlockAnimating,
                            expandVertically = useFixedPinGateLayout,
                            submitButtonText = if (uiState.pinLockoutRemainingSeconds > 0) {
                                "Locked (${com.example.app.domain.model.PinLockoutPolicy.formatDurationMmSs(uiState.pinLockoutRemainingSeconds)})"
                            } else {
                                "Slide to Unlock"
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        TextButton(
                            onClick = {
                                onClearPinResetError()
                                showForgotPinDialog = true
                            },
                            enabled = !uiState.isAuthLoading && !uiState.isResettingPin,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LockReset,
                                contentDescription = null,
                                tint = IndigoSoft,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = "Forgot PIN? Reset Now",
                                color = IndigoSoft,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (showForgotPinDialog) {
                            ParentPinRecoveryDialog(
                                title = "Reset Parent PIN",
                                initialEmail = uiState.parentEmail,
                                allowCurrentPinMode = false,
                                isLoading = uiState.isResettingPin,
                                isSendingResetEmail = uiState.isSendingResetEmail,
                                resetEmailMessage = uiState.resetEmailMessage,
                                remoteError = uiState.pinResetError,
                                onClearRemoteError = onClearPinResetError,
                                onDismiss = {
                                    onClearPinResetError()
                                    showForgotPinDialog = false
                                },
                                onSubmitFingerprint = { newPin ->
                                    onResetPinWithFingerprint(newPin) {
                                        showForgotPinDialog = false
                                    }
                                },
                                onSubmitPassword = { resetEmail, accountPassword, newPin ->
                                    onResetPinWithPassword(resetEmail, accountPassword, newPin) {
                                        showForgotPinDialog = false
                                    }
                                },
                                onSendResetEmail = onSendPasswordResetEmail
                            )
                        }
                    }
                }

                ParentAuthStage.AUTHENTICATED -> Unit
            }
        }
    }
}

internal enum class PinRecoveryMode(val label: String) {
    CURRENT_PIN("Current PIN"),
    FINGERPRINT("Fingerprint"),
    EMAIL_PASSWORD("Email / Password")
}

@Composable
internal fun ParentPinRecoveryDialog(
    title: String,
    initialEmail: String,
    allowCurrentPinMode: Boolean,
    isLoading: Boolean,
    isSendingResetEmail: Boolean,
    resetEmailMessage: String?,
    remoteError: String?,
    onClearRemoteError: () -> Unit = {},
    onDismiss: () -> Unit,
    onSubmitCurrentPin: ((currentPin: String, newPin: String) -> Unit)? = null,
    onSubmitFingerprint: (newPin: String) -> Unit,
    onSubmitPassword: (email: String, password: String, newPin: String) -> Unit,
    onSendResetEmail: (email: String) -> Unit
) {
    val context = LocalContext.current
    val canUseFingerprint = remember(context) {
        BiometricAuthHelper.canUseDeviceBiometricOrCredential(context)
    }
    var selectedModeName by rememberSaveable(allowCurrentPinMode, canUseFingerprint) {
        mutableStateOf(
            when {
                allowCurrentPinMode -> PinRecoveryMode.CURRENT_PIN.name
                canUseFingerprint -> PinRecoveryMode.FINGERPRINT.name
                else -> PinRecoveryMode.EMAIL_PASSWORD.name
            }
        )
    }
    val mode = PinRecoveryMode.entries.firstOrNull { it.name == selectedModeName }
        ?: if (allowCurrentPinMode) PinRecoveryMode.CURRENT_PIN else PinRecoveryMode.FINGERPRINT

    var currentPin by rememberSaveable { mutableStateOf("") }
    var resetEmail by rememberSaveable(initialEmail) { mutableStateOf(initialEmail) }
    var accountPassword by rememberSaveable { mutableStateOf("") }
    var newPin by rememberSaveable { mutableStateOf("") }
    var confirmPin by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var pendingFingerprintPin by rememberSaveable { mutableStateOf<String?>(null) }

    val credentialLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val pinToApply = pendingFingerprintPin
        pendingFingerprintPin = null
        if (result.resultCode == Activity.RESULT_OK && pinToApply != null) {
            onSubmitFingerprint(pinToApply)
        } else {
            localError = "Device lock verification cancelled."
        }
    }

    val activeError = localError ?: remoteError
    val modes = remember(allowCurrentPinMode) {
        if (allowCurrentPinMode) {
            PinRecoveryMode.entries
        } else {
            listOf(PinRecoveryMode.FINGERPRINT, PinRecoveryMode.EMAIL_PASSWORD)
        }
    }

    fun clearTransientErrors() {
        localError = null
        if (!remoteError.isNullOrBlank()) {
            onClearRemoteError()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isLoading && !isSendingResetEmail) onDismiss() },
        containerColor = SlateCard,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    modes.forEach { option ->
                        FilterChip(
                            selected = mode == option,
                            onClick = {
                                selectedModeName = option.name
                                localError = null
                                onClearRemoteError()
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = when (option) {
                                        PinRecoveryMode.CURRENT_PIN -> Icons.Rounded.Pin
                                        PinRecoveryMode.FINGERPRINT -> Icons.Rounded.Fingerprint
                                        PinRecoveryMode.EMAIL_PASSWORD -> Icons.Rounded.Email
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(option.label, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricIndigo,
                                selectedLabelColor = Color.White,
                                selectedLeadingIconColor = Color.White
                            )
                        )
                    }
                }

                when (mode) {
                    PinRecoveryMode.CURRENT_PIN -> {
                        OutlinedTextField(
                            value = currentPin,
                            onValueChange = { input ->
                                currentPin = input.filter { it.isDigit() }.take(4)
                                clearTransientErrors()
                            },
                            label = { Text("Current 4-Digit PIN") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    PinRecoveryMode.FINGERPRINT -> {
                        Text(
                            text = "Verify your device fingerprint (no account password needed) to set a new 4-digit PIN.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        if (!canUseFingerprint) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(CrimsonBg.copy(alpha = 0.65f))
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = "No fingerprint or screen lock found on this phone. Switch to Email / Password tab or enable screen lock in device Settings.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AmberWarn
                                )
                            }
                        }
                    }

                    PinRecoveryMode.EMAIL_PASSWORD -> {
                        Text(
                            text = "Verify your account password, or send a password reset link to your email first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        OutlinedTextField(
                            value = resetEmail,
                            onValueChange = {
                                resetEmail = it
                                clearTransientErrors()
                            },
                            label = { Text("Account Email") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = {
                                clearTransientErrors()
                                val targetEmail = resetEmail.trim()
                                if (targetEmail.isBlank() || !targetEmail.contains("@")) {
                                    localError = "Enter a valid account email first."
                                } else {
                                    onSendResetEmail(targetEmail)
                                }
                            },
                            enabled = !isLoading && !isSendingResetEmail,
                            border = BorderStroke(1.dp, IndigoSoft.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isSendingResetEmail) {
                                CircularProgressIndicator(
                                    color = IndigoSoft,
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text("Sending Reset Email...", color = IndigoSoft)
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Email,
                                    contentDescription = null,
                                    tint = IndigoSoft,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(
                                    text = "Send Password Reset Email",
                                    color = IndigoSoft,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        if (!resetEmailMessage.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(EmeraldBg.copy(alpha = 0.7f))
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = resetEmailMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = EmeraldSafe
                                )
                            }
                        }
                        OutlinedTextField(
                            value = accountPassword,
                            onValueChange = {
                                accountPassword = it
                                clearTransientErrors()
                            },
                            label = { Text("Account Password") },
                            singleLine = true,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = null
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                OutlinedTextField(
                    value = newPin,
                    onValueChange = { input ->
                        newPin = input.filter { it.isDigit() }.take(4)
                        clearTransientErrors()
                    },
                    label = { Text("New 4-Digit PIN") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { input ->
                        confirmPin = input.filter { it.isDigit() }.take(4)
                        clearTransientErrors()
                    },
                    label = { Text("Confirm 4-Digit PIN") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Updates your Parent PIN and syncs automatically to paired child phones.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                if (!activeError.isNullOrBlank()) {
                    Text(
                        text = activeError,
                        style = MaterialTheme.typography.bodySmall,
                        color = CrimsonAlert
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isLoading && !isSendingResetEmail && pendingFingerprintPin == null,
                onClick = {
                    if (newPin.length != 4) {
                        localError = "Enter a 4-digit numeric PIN."
                        return@Button
                    }
                    if (newPin != confirmPin) {
                        localError = "PIN entries do not match."
                        return@Button
                    }
                    when (mode) {
                        PinRecoveryMode.CURRENT_PIN -> {
                            if (currentPin.length != 4) {
                                localError = "Enter your current 4-digit PIN."
                            } else {
                                onSubmitCurrentPin?.invoke(currentPin, newPin)
                            }
                        }

                        PinRecoveryMode.FINGERPRINT -> {
                            if (!canUseFingerprint) {
                                localError = "No fingerprint or screen lock found on this phone. Use Email / Password reset instead."
                            } else {
                                pendingFingerprintPin = newPin
                                BiometricAuthHelper.authenticateDeviceFingerprint(
                                    context = context,
                                    subtitle = "Verify your device fingerprint to reset your Parent PIN.",
                                    onSuccess = {
                                        pendingFingerprintPin = null
                                        onSubmitFingerprint(newPin)
                                    },
                                    onError = { errMsg ->
                                        pendingFingerprintPin = null
                                        localError = errMsg
                                    },
                                    onFallbackCredentialIntent = { credentialIntent ->
                                        runCatching {
                                            credentialLauncher.launch(credentialIntent)
                                        }.onFailure {
                                            pendingFingerprintPin = null
                                            localError = "Unable to open device lock verification prompt."
                                        }
                                    }
                                )
                            }
                        }

                        PinRecoveryMode.EMAIL_PASSWORD -> {
                            when {
                                resetEmail.isBlank() -> localError = "Enter your account email."
                                accountPassword.length < 6 -> localError = "Password must be at least 6 characters."
                                else -> onSubmitPassword(resetEmail.trim(), accountPassword, newPin)
                            }
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (mode == PinRecoveryMode.FINGERPRINT) EmeraldSafe else ElectricIndigo,
                    contentColor = Color.White
                )
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = when (mode) {
                            PinRecoveryMode.FINGERPRINT -> "Verify & Reset PIN"
                            PinRecoveryMode.CURRENT_PIN -> "Update & Sync PIN"
                            PinRecoveryMode.EMAIL_PASSWORD -> if (allowCurrentPinMode) "Update & Sync PIN" else "Reset & Unlock"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !isLoading && !isSendingResetEmail, onClick = onDismiss) {
                Text("Cancel", color = TextPrimary)
            }
        }
    )
}

@Composable
private fun SavedParentAccountsChooser(
    accounts: List<SavedParentAccount>,
    isAuthLoading: Boolean,
    continuingAccountUid: String?,
    authError: String?,
    onContinueAccount: (SavedParentAccount) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onUseAnotherAccount: () -> Unit
) {
    GuardianCard {
        if (accounts.size == 1) {
            val account = accounts.first()
            val accountKey = account.uid.ifBlank { account.email }
            val isLoadingThis = continuingAccountUid == accountKey
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(6.dp))
                CircularParentAvatar(
                    nickname = account.displayName,
                    avatarBase64 = account.avatarBase64,
                    size = 82.dp
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = account.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = account.email,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (!authError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    SavedAccountErrorBanner(message = authError)
                }

                Spacer(modifier = Modifier.height(18.dp))
                Button(
                    onClick = { onContinueAccount(account) },
                    enabled = !isAuthLoading,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricIndigo,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    if (isLoadingThis || isAuthLoading) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            text = "Continue as ${account.displayName}",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onUseAnotherAccount,
                    enabled = !isAuthLoading,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, SlateBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Text(
                        text = "Use another account",
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = { onRemoveAccount(accountKey) },
                    enabled = !isAuthLoading
                ) {
                    Text(
                        text = "Remove saved profile",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Saved Parent Accounts",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = "Tap an account to continue in one tap.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                accounts.forEach { account ->
                    val accountKey = account.uid.ifBlank { account.email }
                    val isLoadingThis = continuingAccountUid == accountKey
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MidnightSlate,
                        border = BorderStroke(1.dp, SlateBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = !isAuthLoading) { onContinueAccount(account) }
                                    .padding(vertical = 2.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularParentAvatar(
                                    nickname = account.displayName,
                                    avatarBase64 = account.avatarBase64,
                                    size = 42.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = account.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = account.email,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isLoadingThis) {
                                    CircularProgressIndicator(
                                        color = IndigoSoft,
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = ElectricIndigo.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = "Continue",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = IndigoSoft,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = { onRemoveAccount(accountKey) },
                                enabled = !isAuthLoading,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Remove ${account.displayName}",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                if (!authError.isNullOrBlank()) {
                    SavedAccountErrorBanner(message = authError)
                }

                OutlinedButton(
                    onClick = onUseAnotherAccount,
                    enabled = !isAuthLoading,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, SlateBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Text(
                        text = "Log in with another account",
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedAccountErrorBanner(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CrimsonBg.copy(alpha = 0.7f))
            .padding(12.dp)
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = CrimsonAlert
        )
    }
}
