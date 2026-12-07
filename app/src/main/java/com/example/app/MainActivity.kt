package com.example.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.app.di.AppContainer
import com.example.app.domain.model.AppRole
import com.example.app.service.monitor.AppIconManager
import com.example.app.ui.child.ChildPairingScreen
import com.example.app.ui.child.ChildProtectedScreen
import com.example.app.ui.child.ChildScreenStage
import com.example.app.ui.child.ChildSetupWizardScreen
import com.example.app.ui.child.ChildViewModel
import com.example.app.ui.onboarding.RoleSelectionScreen
import com.example.app.ui.onboarding.SplashScreen
import com.example.app.ui.parent.ParentAuthScreen
import com.example.app.ui.parent.ParentAuthStage
import com.example.app.ui.parent.ParentDashboardScreen
import com.example.app.ui.parent.ParentViewModel
import com.example.app.ui.theme.ShieldGuardTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        val container = (application as GuardianApplication).container
        setContent {
            ShieldGuardTheme {
                var splashComplete by rememberSaveable { mutableStateOf(false) }

                Crossfade(
                    targetState = splashComplete,
                    animationSpec = tween(durationMillis = 420),
                    label = "splashCrossfade"
                ) { ready ->
                    if (!ready) {
                        SplashScreen(onFinished = { splashComplete = true })
                    } else {
                        ShieldGuardAppRoot(container = container, activityContext = this)
                    }
                }
            }
        }
    }
}

@Composable
private fun ShieldGuardAppRoot(
    container: AppContainer,
    activityContext: ComponentActivity
) {
    val activeRole by container.preferences.roleFlow.collectAsStateWithLifecycle()

    LaunchedEffect(activeRole) {
        if (activeRole != AppRole.CHILD) {
            AppIconManager.ensureLauncherVisible(activityContext)
        }
    }

    AnimatedContent(
        targetState = activeRole,
        transitionSpec = {
            (fadeIn(tween(260)) + scaleIn(initialScale = 0.98f, animationSpec = tween(260))) togetherWith
                fadeOut(tween(180))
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
                    transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(180)) },
                    label = "parentAuthTransition"
                ) { needsAuth ->
                    if (needsAuth) {
                        ParentAuthScreen(
                            uiState = uiState,
                            onSignIn = parentVm::signIn,
                            onRegister = parentVm::register,
                            onCreatePin = parentVm::createParentPin,
                            onVerifyPin = parentVm::verifyParentPin,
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
                            onToggleDeviceLock = parentVm::setDeviceLocked,
                            onToggleStudyMode = parentVm::setStudyMode,
                            onToggleCutAllSocialInternet = parentVm::setCutAllSocialInternet,
                            onToggleDoomscrollGuard = parentVm::setDoomscrollGuard,
                            onApplyReelsLimit = parentVm::applyReelsLimit,
                            onToggleAppLock = parentVm::toggleAppLock,
                            onToggleInternetKillSwitch = parentVm::toggleInternetKillSwitch,
                            onUpdateDnsShield = parentVm::updateDnsShield,
                            onAddBlockedDomain = parentVm::addBlockedDomain,
                            onRemoveBlockedDomain = parentVm::removeBlockedDomain,
                            onToggleHideChildApp = parentVm::setHideAppIcon,
                            onToggleRequirePinAfterBoot = parentVm::setRequirePinAfterBoot,
                            onToggleBlockPowerMenu = parentVm::setBlockPowerMenu,
                            onUnlinkChild = parentVm::unlinkSelectedChild,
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
                    transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(180)) },
                    label = "childStageTransition"
                ) { stage ->
                    when (stage) {
                        ChildScreenStage.PAIRING -> {
                            BackHandler(enabled = !uiState.isPairingLoading) {
                                childVm.switchRoleBeforePairing()
                            }
                            ChildPairingScreen(
                                uiState = uiState,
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
                                showBackToProtection = isReview,
                                onBackToProtection = {
                                    childVm.closeSetupReviewIfAlreadyComplete()
                                }
                            )
                        }

                        ChildScreenStage.PROTECTED_IDLE -> {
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
