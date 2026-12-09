package com.example.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import com.example.app.ui.child.ChildPairingScreen
import com.example.app.ui.child.ChildProtectedScreen
import com.example.app.ui.child.ChildScreenStage
import com.example.app.ui.child.ChildSetupWizardScreen
import com.example.app.ui.child.ChildViewModel
import com.example.app.ui.child.StealthCalculatorScreen
import com.example.app.ui.onboarding.RoleSelectionScreen
import com.example.app.ui.onboarding.SplashScreen
import com.example.app.ui.parent.ParentAuthScreen
import com.example.app.ui.parent.ParentAuthStage
import com.example.app.ui.parent.ParentDashboardScreen
import com.example.app.ui.parent.ParentViewModel
import com.example.app.ui.theme.ShieldGuardTheme

class MainActivity : ComponentActivity() {

    private var pendingInviteUrlState by mutableStateOf("")
    private var launchedFromStealthState by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        val container = (application as GuardianApplication).container
        GuardianForegroundService.clearAllAppNotifications(this)
        launchedFromStealthState = AppIconManager.isLaunchedFromStealthAlias(intent)
        extractInviteUrlFromIntent(intent)?.let { url ->
            pendingInviteUrlState = url
            if (container.preferences.getRole() == AppRole.UNASSIGNED) {
                container.preferences.setRole(AppRole.CHILD)
            }
        }
        setContent {
            ShieldGuardTheme {
                var splashComplete by rememberSaveable { mutableStateOf(launchedFromStealthState) }

                Crossfade(
                    targetState = splashComplete,
                    animationSpec = tween(durationMillis = 200),
                    label = "splashCrossfade"
                ) { ready ->
                    if (!ready) {
                        SplashScreen(onFinished = { splashComplete = true })
                    } else {
                        ShieldGuardAppRoot(
                            container = container,
                            activityContext = this,
                            launchedFromStealthAlias = launchedFromStealthState,
                            initialInviteUrl = pendingInviteUrlState
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchedFromStealthState = AppIconManager.isLaunchedFromStealthAlias(intent)
        val container = (application as GuardianApplication).container
        extractInviteUrlFromIntent(intent)?.let { url ->
            pendingInviteUrlState = url
            if (container.preferences.getRole() == AppRole.UNASSIGNED) {
                container.preferences.setRole(AppRole.CHILD)
            }
        }
    }

    private fun extractInviteUrlFromIntent(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val dataStr = intent.dataString?.trim().orEmpty()
        if (dataStr.isBlank()) return null
        return if (PairingPayloadParser.extractPairingCode(dataStr) != null) dataStr else null
    }
}

@Composable
private fun ShieldGuardAppRoot(
    container: AppContainer,
    activityContext: ComponentActivity,
    launchedFromStealthAlias: Boolean = false,
    initialInviteUrl: String = ""
) {
    val activeRole by container.preferences.roleFlow.collectAsStateWithLifecycle()
    val savedHideMode by container.preferences.childHideAppModeFlow.collectAsStateWithLifecycle()

    LaunchedEffect(activeRole, savedHideMode) {
        if (activeRole != AppRole.CHILD) {
            AppIconManager.ensureLauncherVisible(activityContext)
            AppIconManager.syncTaskVisibility(activityContext, HideAppMode.VISIBLE)
        } else if (container.preferences.isChildPaired()) {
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

    AnimatedContent(
        targetState = activeRole,
        transitionSpec = {
            (fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.98f, animationSpec = tween(200, easing = FastOutSlowInEasing))) togetherWith
                (fadeOut(tween(130)) + scaleOut(targetScale = 1.01f, animationSpec = tween(130)))
        },
        label = "roleRootTransition"
    ) { role ->
        when (role) {
            AppRole.UNASSIGNED -> {
                RoleSelectionScreen(
                    onSelectParent = { container.preferences.setRole(AppRole.PARENT) },
                    onSelectChild = { container.preferences.setRole(AppRole.CHILD) }
                )
            }

            AppRole.PARENT -> {
                val parentVm: ParentViewModel = viewModel(
                    factory = ParentViewModel.Factory(
                        preferences = container.preferences,
                        firebaseRepository = container.firebaseRepository,
                        presenceManager = container.presenceManager
                    )
                )
                val uiState by parentVm.uiState.collectAsStateWithLifecycle()

                AnimatedContent(
                    targetState = uiState.authStage != ParentAuthStage.AUTHENTICATED,
                    transitionSpec = {
                        (fadeIn(tween(190, easing = FastOutSlowInEasing)) +
                            scaleIn(initialScale = 0.98f, animationSpec = tween(190, easing = FastOutSlowInEasing))) togetherWith
                            fadeOut(tween(120))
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
                            onResetPinWithPassword = parentVm::resetPinWithAccountPassword,
                            onClearPinResetError = parentVm::clearPinResetError,
                            onBackToRoles = parentVm::switchRoleWithoutSignOut,
                            onSignOut = parentVm::signOutAndSwitchRole,
                            onClearAuthError = parentVm::clearAuthError
                        )
                    } else {
                        ParentDashboardScreen(
                            uiState = uiState,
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
                            onToggleStudyMode = parentVm::setStudyMode,
                            onToggleCutAllSocialInternet = parentVm::setCutAllSocialInternet,
                            onToggleDoomscrollGuard = parentVm::setDoomscrollGuard,
                            onApplyReelsLimit = parentVm::applyReelsLimit,
                            onSetAppReelsLimit = parentVm::setAppReelsLimit,
                            onToggleAppLock = parentVm::toggleAppLock,
                            onToggleInternetKillSwitch = parentVm::toggleInternetKillSwitch,
                            onUpdateDnsShield = parentVm::updateDnsShield,
                            onAddBlockedDomain = parentVm::addBlockedDomain,
                            onRemoveBlockedDomain = parentVm::removeBlockedDomain,
                            onToggleHideChildApp = parentVm::setHideAppIcon,
                            onToggleProtection = parentVm::setProtectionEnabled,
                            onToggleRequirePinAfterBoot = parentVm::setRequirePinAfterBoot,
                            onToggleBlockPowerMenu = parentVm::setBlockPowerMenu,
                            onUnlinkChild = parentVm::unlinkSelectedChild,
                            onChangePinWithCurrentPin = parentVm::changePinWithCurrentPin,
                            onResetPinWithPassword = parentVm::resetPinWithAccountPassword,
                            onClearPinResetError = parentVm::clearPinResetError,
                            onDismissBanner = parentVm::dismissBanner,
                            onSwitchRole = parentVm::switchRoleWithoutSignOut,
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

                AnimatedContent(
                    targetState = uiState.stage,
                    transitionSpec = {
                        (fadeIn(tween(300, easing = FastOutSlowInEasing)) +
                            slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it / 8 }) togetherWith
                            (fadeOut(tween(200)) +
                                slideOutHorizontally(tween(200)) { -it / 10 })
                    },
                    label = "childStageTransition"
                ) { stage ->
                    when (stage) {
                        ChildScreenStage.PAIRING -> {
                            BackHandler(enabled = !uiState.isPairingLoading) {
                                childVm.switchRoleBeforePairing()
                            }
                            ChildPairingScreen(
                                uiState = uiState,
                                initialInviteUrl = initialInviteUrl,
                                onPairSubmitted = childVm::pairWithCodeOrQr,
                                onBackToRoles = childVm::switchRoleBeforePairing
                            )
                        }

                        ChildScreenStage.SETUP_WIZARD -> {
                            val isReview = container.preferences.isChildSetupComplete()
                            BackHandler(enabled = isReview) {
                                childVm.closeSetupReviewIfAlreadyComplete()
                            }
                            ChildSetupWizardScreen(
                                uiState = uiState,
                                onRefreshPermissions = childVm::refreshPermissions,
                                onCompleteSetup = childVm::completeSetupWizard,
                                onPairedRevealFinished = childVm::markPairedRevealComplete,
                                showBackToProtection = isReview,
                                onBackToProtection = {
                                    childVm.closeSetupReviewIfAlreadyComplete()
                                }
                            )
                        }

                        ChildScreenStage.PROTECTED_IDLE -> {
                            var stealthUnlocked by rememberSaveable { mutableStateOf(false) }
                            val lifecycleOwner = LocalLifecycleOwner.current
                            DisposableEffect(lifecycleOwner) {
                                val observer = LifecycleEventObserver { _, event ->
                                    if (event == Lifecycle.Event.ON_STOP) {
                                        stealthUnlocked = false
                                    }
                                }
                                lifecycleOwner.lifecycle.addObserver(observer)
                                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                            }
                            val effectiveHideMode = uiState.policy?.effectiveHideAppMode() ?: savedHideMode
                            val showCalculatorDecoy = !stealthUnlocked &&
                                effectiveHideMode != HideAppMode.VISIBLE &&
                                (effectiveHideMode == HideAppMode.STEALTH_CALCULATOR || launchedFromStealthAlias)

                            if (showCalculatorDecoy) {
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
                                    onVerifyAndOpenSettings = childVm::openSetupReviewWithPin,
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
