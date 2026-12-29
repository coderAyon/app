package com.example.app

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.textclassifier.TextClassifier
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.app.di.AppContainer
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.HideAppMode
import com.example.app.domain.model.PairingPayloadParser
import com.example.app.service.monitor.AppIconManager
import com.example.app.service.monitor.GuardianForegroundService
import com.example.app.ui.personal.PersonalDashboard
import com.example.app.ui.personal.UseModePicker
import com.example.app.ui.child.ChildPairingScreen
import com.example.app.ui.child.ChildProtectedScreen
import com.example.app.ui.child.ChildScreenStage
import com.example.app.ui.child.ChildSetupWizardScreen
import com.example.app.ui.child.ChildViewModel
import com.example.app.ui.child.InviteJoinDialog
import com.example.app.ui.child.StealthCalculatorScreen
import com.example.app.ui.onboarding.RoleSelectionScreen
import com.example.app.ui.onboarding.SplashScreen
import com.example.app.ui.parent.ParentAuthScreen
import com.example.app.ui.parent.ParentAuthStage
import com.example.app.ui.parent.ParentDashboardScreen
import com.example.app.ui.parent.ParentViewModel
import com.example.app.ui.theme.ShieldGuardTheme

private val ScreenEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

class MainActivity : ComponentActivity() {

    private var pendingInviteUrlState by mutableStateOf("")
    private var pendingInviteSeqState by mutableStateOf(0L)
    private var pendingSwitchToChildInviteUrlState by mutableStateOf("")
    private var pendingJoinUrlState by mutableStateOf("")
    private var joinUrlFromClipboard = false
    private var clipboardInviteChecked = false
    private var inviteBannerNoticeState by mutableStateOf<String?>(null)
    private var launchedFromStealthState by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        val container = (application as GuardianApplication).container
        GuardianForegroundService.clearAllAppNotifications(this)
        launchedFromStealthState = AppIconManager.isLaunchedFromStealthAlias(intent)
        handleIncomingInviteIntent(intent, container)
        setContent {
            ShieldGuardTheme {
                val rootRole by container.preferences.roleFlow.collectAsStateWithLifecycle()
                LaunchedEffect(rootRole) {
                    if (rootRole != AppRole.CHILD && rootRole != AppRole.PERSONAL && launchedFromStealthState) {
                        launchedFromStealthState = false
                    }
                }
                var splashComplete by rememberSaveable { mutableStateOf(launchedFromStealthState) }

                Crossfade(
                    targetState = splashComplete,
                    animationSpec = tween(durationMillis = 250, easing = ScreenEasing),
                    label = "splashCrossfade"
                ) { ready ->
                    if (!ready) {
                        SplashScreen(onFinished = { splashComplete = true })
                    } else {
                        ShieldGuardAppRoot(
                            container = container,
                            activityContext = this,
                            launchedFromStealthAlias = launchedFromStealthState,
                            initialInviteUrl = pendingInviteUrlState,
                            inviteEventSeq = pendingInviteSeqState,
                            onConsumeInviteUrl = { pendingInviteUrlState = "" }
                        )
                    }
                }

                if (splashComplete && pendingJoinUrlState.isNotBlank()) {
                    InviteJoinDialog(
                        inviteUrl = pendingJoinUrlState,
                        firebaseRepository = container.firebaseRepository,
                        quietIfInvalid = joinUrlFromClipboard,
                        onJoin = {
                            val url = pendingJoinUrlState
                            pendingJoinUrlState = ""
                            container.preferences.setRole(AppRole.CHILD)
                            pendingInviteUrlState = url
                            pendingInviteSeqState++
                        },
                        onDismiss = {
                            declinedInvite = pendingJoinUrlState
                            pendingJoinUrlState = ""
                        }
                    )
                }

                if (pendingSwitchToChildInviteUrlState.isNotBlank()) {
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { pendingSwitchToChildInviteUrlState = "" },
                        title = { androidx.compose.material3.Text("Switch to Child Mode?") },
                        text = {
                            androidx.compose.material3.Text(
                                "This invite link pairs a device in Child Mode. Switch this screen to Child Mode and pre-fill the invite link?"
                            )
                        },
                        confirmButton = {
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    val url = pendingSwitchToChildInviteUrlState
                                    pendingSwitchToChildInviteUrlState = ""
                                    container.preferences.setRole(AppRole.CHILD)
                                    pendingInviteUrlState = url
                                    pendingInviteSeqState++
                                }
                            ) {
                                androidx.compose.material3.Text("Switch & Fill")
                            }
                        },
                        dismissButton = {
                            androidx.compose.material3.TextButton(
                                onClick = { pendingSwitchToChildInviteUrlState = "" }
                            ) {
                                androidx.compose.material3.Text("Stay in Parent Mode")
                            }
                        }
                    )
                }

                inviteBannerNoticeState?.let { notice ->
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { inviteBannerNoticeState = null },
                        title = { androidx.compose.material3.Text("Invite Link") },
                        text = { androidx.compose.material3.Text(notice) },
                        confirmButton = {
                            androidx.compose.material3.TextButton(
                                onClick = { inviteBannerNoticeState = null }
                            ) {
                                androidx.compose.material3.Text("OK")
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchedFromStealthState = AppIconManager.isLaunchedFromStealthAlias(intent)
        val container = (application as GuardianApplication).container
        handleIncomingInviteIntent(intent, container)
    }

    private fun handleIncomingInviteIntent(intent: Intent?, container: AppContainer) {
        val url = extractInviteUrlFromIntent(intent) ?: return
        intent?.data = null
        val role = container.preferences.getRole()
        when {
            role == AppRole.PERSONAL -> {
                inviteBannerNoticeState = "Switch to Remote Control from Personal Use settings before opening this invite."
            }
            container.preferences.isChildPaired() -> {
                inviteBannerNoticeState = "This child device is already paired to a Parent Console."
            }
            role == AppRole.PARENT && container.preferences.getParentId().isNotBlank() -> {
                pendingSwitchToChildInviteUrlState = url
            }
            else -> {
                joinUrlFromClipboard = false
                pendingJoinUrlState = url
            }
        }
    }

    // An app installed from a web page cannot know which link led there, so the invite page leaves
    // the link on the clipboard. Android only lets the focused window read it.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || clipboardInviteChecked) return
        clipboardInviteChecked = true
        val preferences = (application as GuardianApplication).container.preferences
        if (preferences.getRole() != AppRole.UNASSIGNED || pendingJoinUrlState.isNotBlank()) return
        val invite = runCatching { readInviteFromClipboard() }.getOrNull() ?: return
        if (invite == declinedInvite) return
        joinUrlFromClipboard = true
        pendingJoinUrlState = invite
    }

    private fun readInviteFromClipboard(): String? {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return null
        val about = clipboard.primaryClipDescription ?: return null
        if (!about.hasMimeType("text/*")) return null
        // Reading shows a system notice, so leave text alone that surely holds no link.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            about.classificationStatus == ClipDescription.CLASSIFICATION_COMPLETE &&
            about.getConfidenceScore(TextClassifier.TYPE_URL) <= 0f
        ) return null
        val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)
        return PairingPayloadParser.extractVerifiedInviteUrl(text?.toString())
    }

    private fun extractInviteUrlFromIntent(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val dataStr = intent.dataString?.trim().orEmpty()
        if (dataStr.isBlank()) return null
        return if (PairingPayloadParser.extractPairingCode(dataStr) != null) dataStr else null
    }

    private companion object {
        /** Outlives a screen rotation, so "Not now" is asked once. */
        var declinedInvite = ""
    }
}

@Composable
private fun ShieldGuardAppRoot(
    container: AppContainer,
    activityContext: ComponentActivity,
    launchedFromStealthAlias: Boolean = false,
    initialInviteUrl: String = "",
    inviteEventSeq: Long = 0L,
    onConsumeInviteUrl: () -> Unit = {}
) {
    val activeRole by container.preferences.roleFlow.collectAsStateWithLifecycle()
    val savedHideMode by container.preferences.childHideAppModeFlow.collectAsStateWithLifecycle()

    LaunchedEffect(activeRole, savedHideMode) {
        if (activeRole != AppRole.CHILD && activeRole != AppRole.PERSONAL) {
            AppIconManager.ensureLauncherVisible(activityContext)
            AppIconManager.syncTaskVisibility(activityContext, HideAppMode.VISIBLE)
        } else if (container.preferences.isLocalProtectionDevice()) {
            AppIconManager.syncLauncherVisibility(
                context = activityContext,
                hideAppMode = savedHideMode,
                hideAppIcon = savedHideMode != HideAppMode.VISIBLE,
                role = activeRole,
                isChildPaired = true
            )
            AppIconManager.syncTaskVisibility(activityContext, savedHideMode)
        }
    }

    var remotePicker by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }

    AnimatedContent(
        targetState = activeRole,
        transitionSpec = {
            (fadeIn(tween(250, easing = ScreenEasing)) +
                slideInVertically(tween(300, easing = ScreenEasing)) { it / 20 }) togetherWith fadeOut(tween(170))
        },
        label = "roleRootTransition"
    ) { role ->
        when (role) {
            AppRole.UNASSIGNED -> {
                AnimatedContent(
                    targetState = remotePicker || initialInviteUrl.isNotBlank(),
                    transitionSpec = {
                        (fadeIn(tween(240, easing = ScreenEasing)) +
                            slideInHorizontally(tween(280, easing = ScreenEasing)) {
                                if (targetState) it / 8 else -it / 8
                            }) togetherWith
                            (fadeOut(tween(160)) +
                                slideOutHorizontally(tween(160)) {
                                    if (targetState) -it / 10 else it / 10
                                })
                    },
                    label = "useModeRolePickerTransition"
                ) { showRemoteRoles ->
                    if (showRemoteRoles) {
                        androidx.activity.compose.BackHandler { remotePicker = false }
                        RoleSelectionScreen(
                            onSelectParent = { remotePicker = false; container.preferences.setRole(AppRole.PARENT) },
                            onSelectChild = { remotePicker = false; container.preferences.setRole(AppRole.CHILD) }
                        )
                    } else {
                        UseModePicker(
                            onPersonal = { container.preferences.setRole(AppRole.PERSONAL) },
                            onRemote = { remotePicker = true }
                        )
                    }
                }
            }

            AppRole.PERSONAL -> PersonalDashboard(container, launchedFromStealthAlias)

            AppRole.PARENT -> {
                val parentVm: ParentViewModel = viewModel(
                    factory = ParentViewModel.Factory(
                        preferences = container.preferences,
                        firebaseRepository = container.firebaseRepository,
                        presenceManager = container.presenceManager
                    )
                )
                LaunchedEffect(activeRole) {
                    if (activeRole == AppRole.PARENT) {
                        parentVm.syncActiveSessionFromAuth()
                    }
                }
                val uiState by parentVm.uiState.collectAsStateWithLifecycle()

                AnimatedContent(
                    targetState = uiState.authStage != ParentAuthStage.AUTHENTICATED,
                    transitionSpec = {
                        (fadeIn(tween(260, easing = ScreenEasing)) +
                            slideInHorizontally(tween(300, easing = ScreenEasing)) { if (targetState) -it / 14 else it / 14 }) togetherWith
                            (fadeOut(tween(160)) +
                                slideOutHorizontally(tween(160)) { if (targetState) it / 14 else -it / 14 })
                    },
                    label = "parentAuthTransition"
                ) { needsAuth ->
                    if (needsAuth) {
                        ParentAuthScreen(
                            uiState = uiState,
                            onSignIn = parentVm::signIn,
                            onRegister = parentVm::register,
                            onCreatePin = parentVm::createParentPin,
                            onVerifyPin = parentVm::verifyParentPin,
                            onBiometricVerified = parentVm::onBiometricUnlockSucceeded,
                            onBiometricError = parentVm::onBiometricUnlockFailed,
                            onResetPinWithPassword = parentVm::resetPinWithAccountPassword,
                            onResetPinWithFingerprint = parentVm::resetPinWithFingerprintVerified,
                            onSendPasswordResetEmail = parentVm::sendPasswordResetEmail,
                            onClearPinError = parentVm::clearPinError,
                            onClearPinResetError = parentVm::clearPinResetError,
                            onBackToRoles = parentVm::switchRoleWithoutSignOut,
                            onSignOut = parentVm::signOutAndSwitchRole,
                            onSwitchAccount = parentVm::switchParentAccount,
                            onContinueSavedAccount = parentVm::continueWithSavedAccount,
                            onRemoveSavedAccount = parentVm::removeSavedParentAccount,
                            onClearAuthError = parentVm::clearAuthError
                        )
                    } else {
                        var showPersonalIntro by rememberSaveable {
                            mutableStateOf(!container.preferences.hasSeenPersonalUseIntro())
                        }
                        fun dismissPersonalIntro() {
                            showPersonalIntro = false
                            container.preferences.markPersonalUseIntroSeen()
                        }
                        if (showPersonalIntro && activeRole == AppRole.PARENT) {
                            androidx.compose.material3.AlertDialog(
                                onDismissRequest = ::dismissPersonalIntro,
                                title = { androidx.compose.material3.Text("Choose how to use ShieldGuard") },
                                text = { androidx.compose.material3.Text("Manage this phone with a Personal PIN, or continue using your Parent Console.") },
                                confirmButton = {
                                    androidx.compose.material3.TextButton(onClick = {
                                        dismissPersonalIntro()
                                        parentVm.switchToPersonalUse()
                                    }) { androidx.compose.material3.Text("For personal use") }
                                },
                                dismissButton = {
                                    androidx.compose.material3.TextButton(onClick = ::dismissPersonalIntro) {
                                        androidx.compose.material3.Text("Keep remote control")
                                    }
                                }
                            )
                        }
                        ParentDashboardScreen(
                            uiState = uiState,
                            onLoadHistory = parentVm::loadHistory,
                            onSelectChild = parentVm::selectChild,
                            onOpenPairSheet = parentVm::openPairSheet,
                            onClosePairSheet = parentVm::closePairSheet,
                            onRegeneratePairCode = parentVm::regeneratePairingCode,
                            onOpenProfileSheet = parentVm::openProfileSheet,
                            onCloseProfileSheet = parentVm::closeProfileSheet,
                            onSaveProfile = parentVm::saveParentProfile,
                            onOpenEditDevice = parentVm::openEditDeviceSheet,
                            onCloseEditDevice = parentVm::closeEditDeviceSheet,
                            onSaveDeviceProfile = parentVm::saveChildDeviceProfile,
                            onOpenAlertsSheet = parentVm::openAlertsSheet,
                            onCloseAlertsSheet = parentVm::closeAlertsSheet,
                            onOpenSchedulesSheet = parentVm::openSchedulesSheet,
                            onCloseSchedulesSheet = parentVm::closeSchedulesSheet,
                            onSaveSchedules = parentVm::saveSchedules,
                            onOpenAllDevicesSheet = parentVm::openAllDevicesSheet,
                            onCloseAllDevicesSheet = parentVm::closeAllDevicesSheet,
                            onRespondToBonusRequest = parentVm::respondToBonusRequest,
                            onInspectExtendRequest = parentVm::openExtendRequestPopup,
                            onCloseExtendRequestPopup = parentVm::closeExtendRequestPopup,
                            onDismissLiveNotification = parentVm::dismissLiveNotification,
                            onDismissAlert = parentVm::dismissAlert,
                            onClearAllAlerts = parentVm::clearAllAlerts,
                            onToggleDeviceLock = parentVm::setDeviceLocked,
                            onToggleStudyMode = { enabled, pkgs -> parentVm.setStudyMode(enabled, pkgs) },
                            onToggleCutAllSocialInternet = { enabled, pkgs -> parentVm.setCutAllSocialInternet(enabled, pkgs) },
                            onToggleDoomscrollGuard = parentVm::setDoomscrollGuard,
                            onApplyReelsLimit = parentVm::applyReelsLimit,
                            onSetAppReelsLimit = parentVm::setAppReelsLimit,
                            onSetAppTimeLimit = parentVm::setAppTimeLimit,
                            onToggleAppLock = parentVm::toggleAppLock,
                            onToggleYoutubeStudyMode = parentVm::setYoutubeStudyMode,
                            onToggleBrowserStudyMode = parentVm::setBrowserStudyMode,
                            onToggleInternetKillSwitch = parentVm::toggleInternetKillSwitch,
                            onUpdateDnsShield = parentVm::updateDnsShield,
                            onAddBlockedDomain = parentVm::addBlockedDomain,
                            onRemoveBlockedDomain = parentVm::removeBlockedDomain,
                            onToggleHideChildApp = parentVm::setHideAppIcon,
                            onToggleProtection = parentVm::setProtectionEnabled,
                            onToggleRequirePinAfterBoot = parentVm::setRequirePinAfterBoot,
                            onToggleBlockPowerMenu = parentVm::setBlockPowerMenu,
                            onToggleAntiBypassGuard = parentVm::setAntiBypassGuard,
                            onUnlinkChild = parentVm::unlinkSelectedChild,
                            onUnlinkAllChildren = parentVm::unlinkAllChildrenBeforeUninstall,
                            onRelinkCatalogDevice = parentVm::openRelinkFromCatalog,
                            onRemoveCatalogDevice = parentVm::removeCatalogDevice,
                            onChangePinWithCurrentPin = parentVm::changePinWithCurrentPin,
                            onResetPinWithPassword = parentVm::resetPinWithAccountPassword,
                            onResetPinWithFingerprint = parentVm::resetPinWithFingerprintVerified,
                            onSendPasswordResetEmail = parentVm::sendPasswordResetEmail,
                            onClearPinResetError = parentVm::clearPinResetError,
                            onDismissBanner = parentVm::dismissBanner,
                            onPairedDeviceShown = parentVm::onPairedDeviceShown,
                            onSwitchRole = parentVm::switchRoleWithoutSignOut,
                            onOpenPersonalUse = {
                                dismissPersonalIntro()
                                parentVm.switchToPersonalUse()
                            },
                            onSignOut = parentVm::signOutAndSwitchRole
                        )
                    }
                }
            }

            AppRole.CHILD -> {
                val childVm: ChildViewModel = viewModel(
                    factory = ChildViewModel.Factory(
                        application = activityContext.application,
                        preferences = container.preferences,
                        policyDao = container.policyDao,
                        dailyUsageDao = container.dailyUsageDao,
                        firebaseRepository = container.firebaseRepository,
                        usageStatsCollector = container.usageStatsCollector,
                        childUnlinkManager = container.childUnlinkManager
                    )
                )
                val uiState by childVm.uiState.collectAsStateWithLifecycle()
                var stealthUnlocked by rememberSaveable { mutableStateOf(false) }
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner, uiState.stage) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_STOP &&
                            uiState.stage != ChildScreenStage.SETUP_WIZARD
                        ) {
                            stealthUnlocked = false
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }
                LaunchedEffect(uiState.stage) {
                    if (uiState.stage == ChildScreenStage.PAIRING) {
                        stealthUnlocked = false
                    } else {
                        onConsumeInviteUrl()
                    }
                }

                AnimatedContent(
                    targetState = uiState.stage,
                    transitionSpec = {
                        (fadeIn(tween(260, easing = ScreenEasing)) +
                            slideInHorizontally(tween(300, easing = ScreenEasing)) {
                                if (targetState.ordinal > initialState.ordinal) it / 14 else -it / 14
                            }) togetherWith
                            (fadeOut(tween(170)) +
                                slideOutHorizontally(tween(170)) { -it / 12 })
                    },
                    label = "childStageTransition"
                ) { stage ->
                    when (stage) {
                        ChildScreenStage.PAIRING -> {
                            BackHandler(enabled = !uiState.isPairingLoading) {
                                onConsumeInviteUrl()
                                childVm.switchRoleBeforePairing()
                            }
                            ChildPairingScreen(
                                uiState = uiState,
                                initialInviteUrl = initialInviteUrl,
                                inviteEventSeq = inviteEventSeq,
                                onPairSubmitted = { payload ->
                                    onConsumeInviteUrl()
                                    childVm.pairWithCodeOrQr(payload)
                                },
                                onBackToRoles = {
                                    onConsumeInviteUrl()
                                    childVm.switchRoleBeforePairing()
                                }
                            )
                        }

                        ChildScreenStage.SETUP_WIZARD -> {
                            val isReview = container.preferences.isChildSetupComplete()
                            val canReturnToProtection = isReview && uiState.allMandatoryGranted
                            BackHandler(enabled = canReturnToProtection) {
                                childVm.closeSetupReviewIfAlreadyComplete()
                            }
                            ChildSetupWizardScreen(
                                uiState = uiState,
                                onRefreshPermissions = childVm::refreshPermissions,
                                onCompleteSetup = childVm::completeSetupWizard,
                                onPairedRevealFinished = childVm::markPairedRevealComplete,
                                showBackToProtection = canReturnToProtection,
                                onBackToProtection = {
                                    childVm.closeSetupReviewIfAlreadyComplete()
                                }
                            )
                        }

                        ChildScreenStage.PROTECTED_IDLE -> {
                            val effectiveHideMode = uiState.policy?.effectiveHideAppMode() ?: savedHideMode
                            val showCalculatorDecoy = !stealthUnlocked &&
                                (effectiveHideMode != HideAppMode.VISIBLE || launchedFromStealthAlias)

                            AnimatedContent(
                                targetState = showCalculatorDecoy,
                                transitionSpec = {
                                    (fadeIn(tween(240, easing = ScreenEasing)) +
                                        scaleIn(initialScale = 0.96f, animationSpec = tween(260, easing = ScreenEasing))) togetherWith
                                        fadeOut(tween(160))
                                },
                                label = "childStealthRevealTransition"
                            ) { decoyActive ->
                                if (decoyActive) {
                                    StealthCalculatorScreen(
                                        onVerifyParentPin = { pin ->
                                            val ok = childVm.verifyParentPin(pin)
                                            if (ok) stealthUnlocked = true
                                            ok
                                        }
                                    )
                                } else {
                                    ChildProtectedScreen(
                                        uiState = uiState,
                                        onRequestBonusReels = childVm::requestBonusReelsFromParent,
                                        onVerifyAndUnlink = childVm::unlinkDeviceWithPin,
                                        onClearPinError = childVm::clearPinError
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
