package com.example.app.service.monitor

import androidx.core.content.res.ResourcesCompat
import android.view.ViewGroup
import android.graphics.drawable.Drawable
import android.graphics.Path
import android.graphics.Paint
import android.graphics.ColorFilter
import android.graphics.Canvas
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.annotation.SuppressLint
import com.example.app.R
import com.example.app.service.accessibility.GuardianAccessibilityService
import com.example.app.ui.components.LockBackdropStyle
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.BonusRequestStatus
import com.example.app.domain.model.PinHasher
import com.example.app.domain.model.SocialAppCatalog

enum class LockOverlayMode {
    DEVICE_LOCKED,
    BOOT_PIN_REQUIRED,
    REELS_LIMIT_REACHED,
    APP_BLOCKED,
    APP_TIME_LIMIT_REACHED,
    MINDFUL_BREAK,
    TAMPER_PIN_PROMPT,
    BROWSER_BLOCKED,
    STUDY_CONTENT_PAUSED;

    fun isMandatoryLock(): Boolean = this == DEVICE_LOCKED || this == BOOT_PIN_REQUIRED
}

class OverlayLockManager(
    private val context: Context,
    private val preferences: AppPreferences
) {
    internal val playbackSilencer by lazy { PlaybackSilencer(context) }

    private val appContext = context.applicationContext
    private val windowManager =
        appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateLock = Any()

    @Volatile
    private var rootOverlayView: View? = null

    @Volatile
    private var activeMode: LockOverlayMode? = null

    @Volatile
    private var pendingMode: LockOverlayMode? = null

    @Volatile
    private var overlaySeq: Long = 0L

    @Volatile
    private var activeOverlayTargetKey: String = ""
    private var pendingTargetKey: String = ""

    @Volatile
    private var activeOverlayAttachedOrAdding: Boolean = false

    @Volatile
    private var failedPinAttempts: Int = 0

    @Volatile
    private var pinLockedUntilElapsedMs: Long = 0L

    @Volatile
    private var lastBonusSubmittedAtMs: Long = 0L

    @Volatile
    private var bonusStatusLabel: TextView? = null

    @Volatile
    private var bonusActionBtn: TextView? = null

    @Volatile
    var onPinBruteForceAttempt: ((Int) -> Unit)? = null

    fun isShowing(): Boolean = synchronized(stateLock) {
        activeOverlayAttachedOrAdding || rootOverlayView?.isAttachedToWindow == true || pendingMode != null
    }

    fun currentMode(): LockOverlayMode? = synchronized(stateLock) {
        activeMode ?: pendingMode
    }

    fun isMandatoryLockActive(): Boolean = synchronized(stateLock) {
        (activeMode ?: pendingMode)?.isMandatoryLock() == true
    }

    fun isOverlayAttached(): Boolean = synchronized(stateLock) {
        activeOverlayAttachedOrAdding || rootOverlayView?.isAttachedToWindow == true
    }

    /** Stops the silencer if no popup is currently attached (guards against detached/raced views). */
    fun stopPlaybackSilencer() {
        val stopNow = {
            if (!isOverlayAttached()) playbackSilencer.stop()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) stopNow() else mainHandler.post { stopNow() }
    }

    private val pinLabel: String get() = if (preferences.isPersonalUse()) "Personal PIN" else "Parent PIN"

    fun showDeviceLocked(
        subtitleOverride: String? = null,
        onEmergencyUnlocked: () -> Unit
    ) {
        showInternal(
            mode = LockOverlayMode.DEVICE_LOCKED,
            badgeText = if (subtitleOverride != null) "SCHEDULED LOCK" else if (preferences.isPersonalUse()) "PERSONAL LOCK" else "REMOTE LOCK ACTIVE",
            headline = if (preferences.isPersonalUse()) "Phone Locked" else "Device Locked by Parent",
            subtitle = subtitleOverride
                ?: if (preferences.isPersonalUse()) "Enter your Personal PIN to unlock this phone." else "Your parent has remotely locked this phone. Enter the 4-digit Parent PIN for emergency unlock.",
            showReturnHomeButton = false,
            showBonusRequestButton = false,
            onReturnHome = {},
            onRequestBonusReels = { _, _ -> },
            onPinUnlocked = onEmergencyUnlocked
        )
    }

    fun showBootPinRequired(onPinVerified: () -> Unit) {
        showInternal(
            mode = LockOverlayMode.BOOT_PIN_REQUIRED,
            badgeText = "POST-RESTART SECURITY LOCK",
            headline = "Device Restarted — Shield PIN Required",
            subtitle = "Enter your 4-digit $pinLabel after restarting this phone.",
            showReturnHomeButton = false,
            showBonusRequestButton = false,
            expandPinByDefault = true,
            onReturnHome = {},
            onRequestBonusReels = { _, _ -> },
            onPinUnlocked = onPinVerified
        )
    }

    fun showReelsLimitReached(
        reelsLimit: Int,
        dailyCount: Int,
        targetPackage: String = "",
        onReturnHome: () -> Unit,
        onRequestBonusReels: (Int, String) -> Unit,
        onParentOverride: () -> Unit
    ) {
        val canonicalPkg = if (targetPackage.isNotBlank()) {
            SocialAppCatalog.canonicalPackageFor(targetPackage)
        } else {
            ""
        }
        val appLabel = if (canonicalPkg.isNotBlank()) {
            SocialAppCatalog.findByPackage(canonicalPkg)?.displayName.orEmpty()
        } else {
            ""
        }
        showInternal(
            mode = LockOverlayMode.REELS_LIMIT_REACHED,
            badgeText = "Daily wellbeing limit",
            headline = if (appLabel.isNotBlank()) "$appLabel Reels limit reached" else "Reels limit reached",
            subtitle = "You watched $dailyCount of $reelsLimit short videos today.",
            showReturnHomeButton = true,
            showBonusRequestButton = !preferences.isPersonalUse(),
            bonusUnitIsMinutes = false,
            targetKey = canonicalPkg.ifBlank { LockOverlayMode.REELS_LIMIT_REACHED.name },
            onReturnHome = onReturnHome,
            onRequestBonusReels = onRequestBonusReels,
            onPinUnlocked = onParentOverride
        )
    }

    fun currentTargetKey(): String = synchronized(stateLock) {
        if (activeMode != null) activeOverlayTargetKey
        else pendingTargetKey.ifBlank { activeOverlayTargetKey }
    }

    fun showStudyContentPaused(
        videoKey: String,
        categoryLabel: String,
        isHarmful: Boolean = false,
        onDismissToScroll: () -> Unit,
        onAllowVideoWithPin: () -> Unit
    ) {
        val title = when {
            isHarmful -> "Unsafe video paused"
            categoryLabel == "YouTube Shorts" -> "Shorts paused"
            else -> "Not a study video"
        }
        showInternal(
            mode = LockOverlayMode.STUDY_CONTENT_PAUSED,
            targetKey = videoKey.ifBlank { LockOverlayMode.STUDY_CONTENT_PAUSED.name },
            badgeText = "",
            headline = title,
            subtitle = "",
            showReturnHomeButton = true,
            showBonusRequestButton = false,
            expandPinByDefault = false,
            returnHomeLabel = "Close",
            navigateHomeOnReturn = false,
            onReturnHome = onDismissToScroll,
            onRequestBonusReels = { _, _ -> },
            onPinUnlocked = onAllowVideoWithPin
        )
    }

    fun showMindfulBreak(
        untilMs: Long,
        onReturnHome: () -> Unit,
        onParentOverride: () -> Unit
    ) {
        val minsLeft = ((untilMs - System.currentTimeMillis() + 59_999L) / 60_000L)
            .coerceAtLeast(1L)
        showInternal(
            mode = LockOverlayMode.MINDFUL_BREAK,
            badgeText = "SMART DOOMSCROLL GUARD",
            headline = "Take a ${minsLeft}-Minute Mindful Break",
            subtitle = "Take a $minsLeft-minute break from short videos, or verify the $pinLabel.",
            showReturnHomeButton = true,
            showBonusRequestButton = false,
            onReturnHome = onReturnHome,
            onRequestBonusReels = { _, _ -> },
            onPinUnlocked = onParentOverride
        )
    }

    fun showAppBlocked(
        appName: String,
        targetPackage: String = "",
        studyModeActive: Boolean,
        onReturnHome: () -> Unit,
        onRequestBonusReels: (Int, String) -> Unit,
        onParentOverride: () -> Unit
    ) {
        val reason = if (preferences.isPersonalUse()) {
            "Enter your Personal PIN for temporary access."
        } else if (studyModeActive) {
            "Study Mode is active. Request temporary access below or wait until Study Mode ends."
        } else {
            "Your parent has locked access to $appName. You can request custom access time below."
        }
        val canonicalPkg = if (targetPackage.isNotBlank()) {
            SocialAppCatalog.canonicalPackageFor(targetPackage)
        } else {
            ""
        }
        showInternal(
            mode = LockOverlayMode.APP_BLOCKED,
            targetKey = canonicalPkg.ifBlank { "APP_BLOCKED:$appName:$studyModeActive" },
            badgeText = if (studyModeActive) "STUDY MODE ACTIVE" else "APP LOCKED",
            headline = if (preferences.isPersonalUse()) "$appName Locked" else "$appName Locked by Parent",
            subtitle = reason,
            showReturnHomeButton = true,
            showBonusRequestButton = !preferences.isPersonalUse(),
            bonusUnitIsMinutes = true,
            expandPinByDefault = false,
            returnHomeLabel = "Return to Home",
            onReturnHome = onReturnHome,
            onRequestBonusReels = onRequestBonusReels,
            onPinUnlocked = onParentOverride
        )
    }

    fun showAppTimeLimitReached(
        appName: String,
        packageName: String,
        limitMinutes: Int,
        dateKey: String,
        onReturnHome: () -> Unit,
        onRequestExtension: (Int, String) -> Unit,
        onParentOverride: () -> Unit
    ) {
        showInternal(
            mode = LockOverlayMode.APP_TIME_LIMIT_REACHED,
            targetKey = "$packageName:$limitMinutes:$dateKey",
            badgeText = "DAILY TIME LIMIT",
            headline = "$appName Time Limit Reached",
            subtitle = if (preferences.isPersonalUse()) "You've used $limitMinutes minutes today. Enter your Personal PIN for temporary access." else "You've used $limitMinutes minutes today. You can ask your parent for more time.",
            showReturnHomeButton = true,
            showBonusRequestButton = !preferences.isPersonalUse(),
            bonusUnitIsMinutes = true,
            expandPinByDefault = false,
            returnHomeLabel = "Return to Home",
            onReturnHome = onReturnHome,
            onRequestBonusReels = onRequestExtension,
            onPinUnlocked = onParentOverride
        )
    }

    fun showTamperPinPrompt(
        actionLabel: String,
        pinLabel: String = "Parent PIN",
        onReturnHome: () -> Unit,
        onPinVerified: () -> Unit
    ) {
        showInternal(
            mode = LockOverlayMode.TAMPER_PIN_PROMPT,
            targetKey = "TAMPER:$actionLabel",
            badgeText = "${pinLabel.uppercase()} REQUIRED",
            headline = "Protection Locked",
            subtitle = "Unlocks $actionLabel for 3 minutes.",
            showReturnHomeButton = true,
            showBonusRequestButton = false,
            expandPinByDefault = true,
            returnHomeLabel = "Cancel",
            onReturnHome = onReturnHome,
            onRequestBonusReels = { _, _ -> },
            onPinUnlocked = onPinVerified
        )
    }

    fun showBrowserBlocked(
        blockedTarget: String,
        isAdultContent: Boolean,
        isStudyFiltered: Boolean = false,
        navigateHome: Boolean = !isAdultContent,
        onReturnHome: () -> Unit,
        onParentOverride: () -> Unit
    ) {
        val cleanTarget = blockedTarget.take(64)
        val isSearchTarget = blockedTarget.startsWith("search:", ignoreCase = true)
        val displayQuery = if (isSearchTarget) {
            cleanTarget.removePrefix("search:").trim().ifBlank { "non-study search" }
        } else {
            cleanTarget
        }
        val subtitleText = when {
            isAdultContent -> "Safe Browsing is on. You can search for something else."
            isStudyFiltered -> "\"$displayQuery\" is not a study topic."
            else -> "\"$cleanTarget\" is on the blocked list."
        }
        val targetKey = if (isStudyFiltered) {
            "BROWSER:STUDY:$cleanTarget"
        } else {
            "BROWSER:$cleanTarget"
        }
        showInternal(
            mode = LockOverlayMode.BROWSER_BLOCKED,
            targetKey = targetKey,
            badgeText = when {
                isAdultContent -> "SAFE BROWSING"
                isStudyFiltered -> "STUDY MODE"
                else -> "WEBSITE RESTRICTED"
            },
            headline = when {
                isAdultContent -> "Page blocked"
                isStudyFiltered -> "Not for study time"
                preferences.isPersonalUse() -> "Site Blocked"
                else -> "Site Blocked by Parent"
            },
            subtitle = subtitleText,
            showReturnHomeButton = true,
            showBonusRequestButton = false,
            expandPinByDefault = false,
            returnHomeLabel = when {
                !navigateHome -> "Search something else"
                else -> "Close"
            },
            navigateHomeOnReturn = navigateHome,
            onReturnHome = onReturnHome,
            onRequestBonusReels = { _, _ -> },
            onPinUnlocked = onParentOverride
        )
    }

    fun updateBonusRequestDecision(status: BonusRequestStatus, decisionTimestampMs: Long) {
        if (lastBonusSubmittedAtMs <= 0L || decisionTimestampMs < lastBonusSubmittedAtMs - 5_000L) return
        mainHandler.post {
            val statusTv = bonusStatusLabel ?: return@post
            val actionBtn = bonusActionBtn ?: return@post
            when (status) {
                BonusRequestStatus.DECLINED -> {
                    statusTv.text = "Parent rejected your request. You can try another amount."
                    statusTv.setTextColor(Color.parseColor("#EF4444"))
                    statusTv.visibility = View.VISIBLE
                    actionBtn.isEnabled = true
                    actionBtn.alpha = 1f
                    actionBtn.text = "Send New Request"
                }
                BonusRequestStatus.APPROVED -> {
                    statusTv.text = "Approved by Parent!"
                    statusTv.setTextColor(Color.parseColor("#059669"))
                    statusTv.visibility = View.VISIBLE
                }
                BonusRequestStatus.PENDING -> Unit
            }
        }
    }

    fun notifyBonusRequestFailed(errorMessage: String) {
        mainHandler.post {
            val statusTv = bonusStatusLabel ?: return@post
            val actionBtn = bonusActionBtn ?: return@post
            statusTv.text = errorMessage.ifBlank { "Could not send request. Check internet and retry." }
            statusTv.setTextColor(Color.parseColor("#EF4444"))
            statusTv.visibility = View.VISIBLE
            actionBtn.isEnabled = true
            actionBtn.alpha = 1f
            actionBtn.text = "Retry Send Request"
        }
    }

    private fun hideSoftKeyboard(anchor: View?) {
        val view = anchor ?: return
        runCatching {
            val imm = appContext.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
            imm?.hideSoftInputFromWindow(view.windowToken, 0)
            view.clearFocus()
        }
    }

    private var topEdgeBlocker: View? = null
    private var topEdgeBlockerManager: WindowManager? = null

    /**
     * While the phone is locked, an invisible strip lies over the status bar and takes the touches there, so the
     * notification panel and the control center cannot be pulled down. Only an accessibility window can be above
     * the status bar. It is no taller than the status bar, so an incoming call can still be answered.
     */
    fun updateTopEdgeBlocker() {
        mainHandler.post {
            topEdgeBlocker?.let { old -> runCatching { topEdgeBlockerManager?.removeViewImmediate(old) } }
            topEdgeBlocker = null
            topEdgeBlockerManager = null
            val locked = synchronized(stateLock) {
                activeMode?.isMandatoryLock() == true && rootOverlayView != null
            }
            val host = GuardianAccessibilityService.windowContext()
            if (!locked || host == null) return@post
            val manager = host.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            val strip = View(host).apply {
                isClickable = true
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                statusBarHeight(),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                title = "ShieldGuard top edge"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            runCatching { manager.addView(strip, params) }.onSuccess {
                topEdgeBlocker = strip
                topEdgeBlockerManager = manager
            }
        }
    }

    @SuppressLint("InternalInsetResource", "DiscouragedApi")
    private fun statusBarHeight(): Int {
        val id = appContext.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id != 0) appContext.resources.getDimensionPixelSize(id) else dp(24)
    }

    fun hideOverlay() {
        val capturedSeq = synchronized(stateLock) {
            overlaySeq++
            pendingMode = null
            pendingTargetKey = ""
            overlaySeq
        }
        val cleanup = cleanup@{
            var existingToHide: View? = null
            synchronized(stateLock) {
                if (overlaySeq != capturedSeq) return@cleanup
                existingToHide = rootOverlayView
                rootOverlayView = null
                activeMode = null
                pendingMode = null
                pendingTargetKey = ""
                activeOverlayTargetKey = ""
                activeOverlayAttachedOrAdding = false
                bonusStatusLabel = null
                bonusActionBtn = null
            }
            val view = existingToHide
            if (view != null) {
                hideSoftKeyboard(view)
                runCatching { windowManager.removeViewImmediate(view) }
            }
            // Stop silencer directly so a view that detached early or raced addView never keeps evicting apps.
            playbackSilencer.stop()
            updateTopEdgeBlocker()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            cleanup()
        } else {
            mainHandler.post { cleanup() }
        }
    }

    private fun showInternal(
        mode: LockOverlayMode,
        badgeText: String,
        headline: String,
        subtitle: String,
        showReturnHomeButton: Boolean,
        showBonusRequestButton: Boolean,
        bonusUnitIsMinutes: Boolean = false,
        expandPinByDefault: Boolean = false,
        returnHomeLabel: String = "Return to Home",
        navigateHomeOnReturn: Boolean = true,
        targetKey: String = mode.name,
        onReturnHome: () -> Unit,
        onRequestBonusReels: (Int, String) -> Unit,
        onPinUnlocked: () -> Unit
    ) {
        val capturedSeq = synchronized(stateLock) {
            val existingMode = activeMode ?: pendingMode
            if (existingMode == LockOverlayMode.DEVICE_LOCKED && mode != LockOverlayMode.DEVICE_LOCKED) {
                return
            }
            if ((existingMode == LockOverlayMode.BOOT_PIN_REQUIRED || existingMode == LockOverlayMode.TAMPER_PIN_PROMPT) &&
                !mode.isMandatoryLock() &&
                mode != existingMode
            ) {
                return
            }
            val effectiveKey = if (pendingMode == mode) pendingTargetKey.ifBlank { activeOverlayTargetKey } else activeOverlayTargetKey
            val alreadyShowingSame = existingMode == mode &&
                effectiveKey == targetKey &&
                (activeOverlayAttachedOrAdding || rootOverlayView?.isAttachedToWindow == true || pendingMode == mode)
            if (alreadyShowingSame) {
                return
            }
            overlaySeq++
            pendingMode = mode
            pendingTargetKey = targetKey
            if (mode == LockOverlayMode.STUDY_CONTENT_PAUSED) {
                activeOverlayTargetKey = targetKey
            }
            overlaySeq
        }

        mainHandler.post {
            if (!Settings.canDrawOverlays(appContext)) {
                synchronized(stateLock) {
                    if (overlaySeq == capturedSeq) {
                        pendingMode = null
                        pendingTargetKey = ""
                    }
                }
                return@post
            }
            val shouldAbort = synchronized(stateLock) {
                if (overlaySeq != capturedSeq) {
                    true
                } else {
                    val cur = activeMode
                    if (pendingMode != mode && cur != mode) {
                        true
                    } else if (cur == LockOverlayMode.DEVICE_LOCKED && mode != LockOverlayMode.DEVICE_LOCKED) {
                        true
                    } else if ((cur == LockOverlayMode.BOOT_PIN_REQUIRED || cur == LockOverlayMode.TAMPER_PIN_PROMPT) &&
                        !mode.isMandatoryLock() &&
                        mode != cur
                    ) {
                        true
                    } else {
                        (activeOverlayAttachedOrAdding || rootOverlayView?.isAttachedToWindow == true) &&
                            cur == mode &&
                            activeOverlayTargetKey == targetKey
                    }
                }
            }
            if (shouldAbort) {
                synchronized(stateLock) {
                    if (overlaySeq == capturedSeq && pendingMode == mode && activeMode != mode) {
                        pendingMode = null
                        pendingTargetKey = ""
                    }
                }
                return@post
            }

            synchronized(stateLock) {
                rootOverlayView?.let { old ->
                    hideSoftKeyboard(old)
                    runCatching { windowManager.removeViewImmediate(old) }
                    rootOverlayView = null
                    activeMode = null
                    activeOverlayTargetKey = ""
                }
                activeOverlayAttachedOrAdding = false
                bonusStatusLabel = null
                bonusActionBtn = null
            }

            val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_SYSTEM_ALERT
            }

            val flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_SECURE

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                windowType,
                flags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
                @Suppress("DEPRECATION")
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }

            runCatching {
                val view = buildOverlayView(
                    mode = mode,
                    badgeText = badgeText,
                    headline = headline,
                    subtitle = subtitle,
                    showReturnHomeButton = showReturnHomeButton,
                    showBonusRequestButton = showBonusRequestButton,
                    bonusUnitIsMinutes = bonusUnitIsMinutes,
                    expandPinByDefault = expandPinByDefault,
                    returnHomeLabel = returnHomeLabel,
                    onReturnHome = {
                        hideOverlay()
                        onReturnHome()
                        if (navigateHomeOnReturn) {
                            navigateHomeFallback()
                        }
                    },
                    onRequestBonusReels = onRequestBonusReels,
                    onPinUnlocked = {
                        hideOverlay()
                        onPinUnlocked()
                    }
                )
                view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {
                        synchronized(stateLock) {
                            if (rootOverlayView === v) {
                                activeOverlayAttachedOrAdding = true
                            }
                        }
                    }

                    override fun onViewDetachedFromWindow(v: View) {
                        val nothingShown = synchronized(stateLock) {
                            if (rootOverlayView === v) {
                                activeOverlayAttachedOrAdding = false
                                rootOverlayView = null
                                activeMode = null
                                activeOverlayTargetKey = ""
                            }
                            rootOverlayView == null
                        }
                        if (nothingShown) playbackSilencer.stop()
                        updateTopEdgeBlocker()
                    }
                })
                windowManager.addView(view, params)
                val staleAfterAdd = synchronized(stateLock) {
                    if (overlaySeq != capturedSeq) {
                        true
                    } else {
                        rootOverlayView = view
                        activeMode = mode
                        pendingMode = null
                        pendingTargetKey = ""
                        activeOverlayTargetKey = targetKey
                        activeOverlayAttachedOrAdding = true
                        false
                    }
                }
                if (staleAfterAdd) {
                    runCatching { windowManager.removeViewImmediate(view) }
                    playbackSilencer.stop()
                    updateTopEdgeBlocker()
                } else {
                    playbackSilencer.start(mode, targetKey)
                    updateTopEdgeBlocker()
                }
            }.onFailure {
                synchronized(stateLock) {
                    if (overlaySeq == capturedSeq) {
                        pendingMode = null
                        pendingTargetKey = ""
                        activeMode = null
                        activeOverlayTargetKey = ""
                        activeOverlayAttachedOrAdding = false
                    }
                    bonusStatusLabel = null
                    bonusActionBtn = null
                }
                playbackSilencer.stop()
            }
        }
    }

    private fun navigateHomeFallback() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { appContext.startActivity(homeIntent) }
    }

    private fun buildOverlayView(
        mode: LockOverlayMode,
        badgeText: String,
        headline: String,
        subtitle: String,
        showReturnHomeButton: Boolean,
        showBonusRequestButton: Boolean,
        bonusUnitIsMinutes: Boolean,
        expandPinByDefault: Boolean,
        returnHomeLabel: String,
        onReturnHome: () -> Unit,
        onRequestBonusReels: (Int, String) -> Unit,
        onPinUnlocked: () -> Unit
    ): View {
        val (accentHex, accentBgHex) = when (mode) {
            LockOverlayMode.DEVICE_LOCKED,
            LockOverlayMode.TAMPER_PIN_PROMPT,
            LockOverlayMode.BROWSER_BLOCKED -> "#DC2F3C" to "#FDE8EA"
            LockOverlayMode.BOOT_PIN_REQUIRED,
            LockOverlayMode.MINDFUL_BREAK,
            LockOverlayMode.APP_BLOCKED, LockOverlayMode.APP_TIME_LIMIT_REACHED,
            LockOverlayMode.STUDY_CONTENT_PAUSED -> "#4350E8" to "#EBEEFF"
            LockOverlayMode.REELS_LIMIT_REACHED -> "#B45309" to "#FFF1D8"
        }
        val accentColor = Color.parseColor(accentHex)
        val accentBgColor = Color.parseColor(accentBgHex)
        val cardOnly = mode == LockOverlayMode.STUDY_CONTENT_PAUSED

        val root = object : FrameLayout(appContext) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                return when (event.keyCode) {
                    KeyEvent.KEYCODE_BACK -> {
                        if (mode == LockOverlayMode.STUDY_CONTENT_PAUSED) {
                            if (event.action == KeyEvent.ACTION_UP) {
                                onReturnHome()
                            }
                            true
                        } else {
                            true
                        }
                    }
                    KeyEvent.KEYCODE_APP_SWITCH,
                    KeyEvent.KEYCODE_MENU -> true
                    else -> super.dispatchKeyEvent(event)
                }
            }
        }.apply {
            // The paused video stays in view behind its card. The window still covers the screen,
            // so touches beside the card do not reach the player.
            background = if (cardOnly) null else LockBackdrop()
            isFocusable = true
            isFocusableInTouchMode = true
            requestFocus()
            setPadding(dp(18), dp(28), dp(18), dp(28))
        }

        val surface = Color.WHITE
        val primaryText = Color.parseColor("#101730")
        val mutedText = Color.parseColor("#55607A")
        val outline = Color.parseColor("#E3E9F6")
        val fieldSurface = Color.parseColor("#F1F4FD")
        val indigo = Color.parseColor("#4350E8")
        val indigoBg = Color.parseColor("#EBEEFF")
        val mint = Color.parseColor("#0E9F6E")
        val mintDarkText = Color.parseColor("#087A54")
        val mintBg = Color.parseColor("#DDF7EB")

        val card = object : LinearLayout(appContext) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val width = MeasureSpec.getSize(widthMeasureSpec).coerceAtMost(dp(460))
                super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightMeasureSpec)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedDrawable(
                fillColor = surface,
                strokeColor = Color.TRANSPARENT,
                strokeWidthPx = 0,
                cornerRadiusPx = dp(30).toFloat()
            )
            setPadding(dp(20), dp(24), dp(20), dp(14))
            // The shadow keeps the white card apart from a white page behind it.
            elevation = dp(16).toFloat()
        }

        val shieldEmblemWrap = FrameLayout(appContext).apply {
            background = roundedDrawable(accentBgColor, Color.TRANSPARENT, 0, dp(22).toFloat())
        }
        val emblemIcon = ImageView(appContext).apply {
            setImageResource(
                when (mode) {
                    LockOverlayMode.REELS_LIMIT_REACHED,
                    LockOverlayMode.APP_TIME_LIMIT_REACHED -> R.drawable.ic_popup_speed
                    LockOverlayMode.DEVICE_LOCKED, LockOverlayMode.APP_BLOCKED,
                    LockOverlayMode.BOOT_PIN_REQUIRED -> R.drawable.ic_popup_lock
                    else -> R.drawable.ic_stat_shield
                }
            )
            setColorFilter(accentColor)
        }
        val emblemIconLp = FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER)
        shieldEmblemWrap.addView(emblemIcon, emblemIconLp)
        card.addView(
            shieldEmblemWrap,
            LinearLayout.LayoutParams(dp(66), dp(66)).apply {
                bottomMargin = dp(12)
            }
        )

        val badge = TextView(appContext).apply {
            text = badgeText
            setTextColor(accentColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            letterSpacing = 0f
            background = roundedDrawable(
                fillColor = accentBgColor,
                strokeColor = Color.TRANSPARENT,
                strokeWidthPx = 0,
                cornerRadiusPx = dp(50).toFloat()
            )
            setPadding(dp(14), dp(5), dp(14), dp(5))
        }
        if (badgeText.isNotBlank()) {
            card.addView(
                badge,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            )
        }

        val titleView = TextView(appContext).apply {
            text = headline
            setTextColor(primaryText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            letterSpacing = -0.02f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(if (subtitle.isBlank()) 18 else 6))
        }
        card.addView(titleView)

        val subtitleView = TextView(appContext).apply {
            text = subtitle
            setTextColor(mutedText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            gravity = Gravity.CENTER
            setLineSpacing(dp(3).toFloat(), 1.0f)
            setPadding(0, 0, 0, dp(16))
        }
        if (subtitle.isNotBlank()) card.addView(subtitleView)

        if (showBonusRequestButton) {
            val unitLabel = if (bonusUnitIsMinutes) "Min" else "Reels"
            val maxAmount = if (bonusUnitIsMinutes) 180 else 200
            val defaultAmount = 15
            var requestExpanded = false

            val expandToggleBtn = TextView(appContext).apply {
                text = if (bonusUnitIsMinutes) "Request More Time" else "Request Extra Reels"
                setTextColor(Color.WHITE)
                minHeight = dp(54)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                gravity = Gravity.CENTER
                background = roundedDrawable(
                    fillColor = indigo,
                    strokeColor = Color.TRANSPARENT,
                    strokeWidthPx = 0,
                    cornerRadiusPx = dp(18).toFloat()
                )
                setPadding(dp(18), dp(12), dp(18), dp(12))
            }
            card.addView(
                expandToggleBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            )

            val requestBox = LinearLayout(appContext).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
                background = roundedDrawable(
                    fillColor = fieldSurface,
                    strokeColor = outline,
                    strokeWidthPx = dp(1),
                    cornerRadiusPx = dp(18).toFloat()
                )
                setPadding(dp(14), dp(12), dp(14), dp(12))
            }

            val reqTitle = TextView(appContext).apply {
                text = if (bonusUnitIsMinutes) "Custom time request" else "Custom Reels request"
                setTextColor(primaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            requestBox.addView(reqTitle)

            val amountInput = EditText(appContext).apply {
                setText(defaultAmount.toString())
                setTextColor(primaryText)
                setHintTextColor(Color.parseColor("#8590A8"))
                hint = if (bonusUnitIsMinutes) "Minutes" else "Reels"
                contentDescription = hint
                minHeight = dp(44)
                inputType = InputType.TYPE_CLASS_NUMBER
                filters = arrayOf(InputFilter.LengthFilter(3))
                textSize = 15f
                gravity = Gravity.CENTER
                background = roundedDrawable(
                    fillColor = surface,
                    strokeColor = outline,
                    strokeWidthPx = dp(1),
                    cornerRadiusPx = dp(14).toFloat()
                )
                setPadding(dp(10), dp(8), dp(10), dp(8))
            }

            val chipsRow = LinearLayout(appContext).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
            }
            val presets = listOf(10, 15, 30)
            val presetChipViews = LinkedHashMap<Int, TextView>()
            fun updatePresetChipStyles(activeValue: Int?) {
                presetChipViews.forEach { (preset, tv) ->
                    val isSelected = activeValue == preset
                    tv.isSelected = isSelected
                    tv.setTextColor(if (isSelected) mintDarkText else primaryText)
                    tv.background = roundedDrawable(
                        fillColor = if (isSelected) mintBg else surface,
                        strokeColor = if (isSelected) mint else outline,
                        strokeWidthPx = dp(1),
                        cornerRadiusPx = dp(14).toFloat()
                    )
                }
            }
            presets.forEachIndexed { index, preset ->
                val chip = TextView(appContext).apply {
                    text = "+$preset $unitLabel"
                    setTextColor(primaryText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    minHeight = dp(42)
                    setPadding(dp(4), dp(6), dp(4), dp(6))
                    setOnClickListener {
                        runCatching { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
                        amountInput.setText(preset.toString())
                        amountInput.setSelection(amountInput.text?.length ?: 0)
                        updatePresetChipStyles(preset)
                    }
                }
                presetChipViews[preset] = chip
                chipsRow.addView(
                    chip,
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (index < presets.lastIndex) marginEnd = dp(6)
                    }
                )
            }
            amountInput.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    val typed = s?.toString()?.trim()?.toIntOrNull()
                    updatePresetChipStyles(if (typed in presets) typed else null)
                }
            })
            updatePresetChipStyles(defaultAmount)
            requestBox.addView(chipsRow)

            val amountRow = LinearLayout(appContext).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val amountLabel = TextView(appContext).apply {
                text = if (bonusUnitIsMinutes) "Minutes requested" else "Custom Reels amount"
                setTextColor(mutedText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            }
            amountRow.addView(amountLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            amountRow.addView(amountInput, LinearLayout.LayoutParams(dp(78), LinearLayout.LayoutParams.WRAP_CONTENT))
            requestBox.addView(
                amountRow,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { bottomMargin = dp(8) }
            )

            val noteInput = EditText(appContext).apply {
                hint = "Note for parent (optional)"
                minHeight = dp(44)
                setTextColor(primaryText)
                setHintTextColor(Color.parseColor("#8590A8"))
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                filters = arrayOf(InputFilter.LengthFilter(80))
                textSize = 13f
                background = roundedDrawable(
                    fillColor = surface,
                    strokeColor = outline,
                    strokeWidthPx = dp(1),
                    cornerRadiusPx = dp(14).toFloat()
                )
                setPadding(dp(10), dp(8), dp(10), dp(8))
            }
            requestBox.addView(
                noteInput,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            )

            val requestBtn = TextView(appContext).apply {
                text = "Send Request"
                setTextColor(Color.WHITE)
                minHeight = dp(50)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                gravity = Gravity.CENTER
                background = roundedDrawable(
                    fillColor = mint,
                    strokeColor = Color.TRANSPARENT,
                    strokeWidthPx = 0,
                    cornerRadiusPx = dp(16).toFloat()
                )
                setPadding(dp(16), dp(11), dp(16), dp(11))
            }
            bonusActionBtn = requestBtn
            requestBox.addView(
                requestBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )

            val reqParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
            card.addView(requestBox, reqParams)

            val statusTv = TextView(appContext).apply {
                text = ""
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                gravity = Gravity.CENTER
                visibility = View.GONE
                setPadding(0, 0, 0, dp(8))
            }
            bonusStatusLabel = statusTv
            card.addView(statusTv)

            requestBtn.setOnClickListener {
                hideSoftKeyboard(noteInput)
                hideSoftKeyboard(amountInput)
                val parsed = amountInput.text?.toString()?.trim()?.toIntOrNull()
                if (parsed == null || parsed <= 0) {
                    statusTv.text = "Enter a valid number (1-$maxAmount)"
                    statusTv.setTextColor(Color.parseColor("#B45309"))
                    statusTv.visibility = View.VISIBLE
                    return@setOnClickListener
                }
                val bounded = parsed.coerceIn(1, maxAmount)
                val customReason = noteInput.text?.toString()?.trim().orEmpty()
                lastBonusSubmittedAtMs = System.currentTimeMillis()
                requestBtn.isEnabled = false
                requestBtn.alpha = 0.72f
                requestBtn.text = "Waiting for Parent..."
                statusTv.text = "Request sent · +$bounded $unitLabel"
                statusTv.setTextColor(mintDarkText)
                statusTv.visibility = View.VISIBLE
                onRequestBonusReels(bounded, customReason)
            }

            expandToggleBtn.setOnClickListener {
                requestExpanded = !requestExpanded
                if (requestExpanded) {
                    requestBox.visibility = View.VISIBLE
                    requestBox.alpha = 0f
                    requestBox.animate().alpha(1f).setDuration(180L).start()
                    expandToggleBtn.text = "Hide Request Options"
                    expandToggleBtn.setTextColor(indigo)
                    expandToggleBtn.background = roundedDrawable(
                        fillColor = indigoBg,
                        strokeColor = Color.TRANSPARENT,
                        strokeWidthPx = 0,
                        cornerRadiusPx = dp(18).toFloat()
                    )
                } else {
                    hideSoftKeyboard(noteInput)
                    hideSoftKeyboard(amountInput)
                    requestBox.visibility = View.GONE
                    expandToggleBtn.text = if (bonusUnitIsMinutes) "Request More Time" else "Request Extra Reels"
                    expandToggleBtn.setTextColor(Color.WHITE)
                    expandToggleBtn.background = roundedDrawable(
                        fillColor = indigo,
                        strokeColor = Color.TRANSPARENT,
                        strokeWidthPx = 0,
                        cornerRadiusPx = dp(18).toFloat()
                    )
                }
            }
        }

        val pinContainer = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = if (expandPinByDefault) View.VISIBLE else View.GONE
            setPadding(0, dp(4), 0, 0)
        }

        val togglePinButton = if (!expandPinByDefault) {
            TextView(appContext).apply {
                text = when {
                    mode == LockOverlayMode.STUDY_CONTENT_PAUSED -> "Play with $pinLabel"
                    showReturnHomeButton -> "Unlock with $pinLabel"
                    else -> "Emergency $pinLabel Unlock"
                }
                setTextColor(primaryText)
                minHeight = dp(54)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                gravity = Gravity.CENTER
                background = roundedDrawable(
                    fillColor = indigoBg,
                    strokeColor = Color.TRANSPARENT,
                    strokeWidthPx = 0,
                    cornerRadiusPx = dp(18).toFloat()
                )
                setPadding(dp(18), dp(12), dp(18), dp(12))
            }.also { btn ->
                card.addView(
                    btn,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                )
            }
        } else {
            null
        }

        var enteredPin = ""
        val dotViews = ArrayList<View>(4)
        val dotsRow = LinearLayout(appContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(8))
        }
        repeat(4) {
            val dot = View(appContext).apply {
                background = roundedDrawable(
                    fillColor = outline,
                    strokeColor = outline,
                    strokeWidthPx = dp(2),
                    cornerRadiusPx = dp(12).toFloat()
                )
            }
            val dotLp = LinearLayout.LayoutParams(dp(15), dp(15)).apply {
                marginStart = dp(9)
                marginEnd = dp(9)
            }
            dotViews.add(dot)
            dotsRow.addView(dot, dotLp)
        }
        pinContainer.addView(dotsRow)

        val errorLabel = TextView(appContext).apply {
            text = "Enter 4-digit $pinLabel"
            setTextColor(mutedText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(12))
        }
        pinContainer.addView(errorLabel)

        fun refreshDots(isError: Boolean = false) {
            dotViews.forEachIndexed { index, view ->
                val filled = index < enteredPin.length
                val fill = when {
                    isError -> Color.parseColor("#DC2F3C")
                    filled -> indigo
                    else -> outline
                }
                val stroke = when {
                    isError -> Color.parseColor("#DC2F3C")
                    filled -> indigo
                    else -> outline
                }
                view.background = roundedDrawable(fill, stroke, dp(2), dp(12).toFloat())
            }
        }

        fun onDigitPressed(digit: String) {
            val nowElapsed = SystemClock.elapsedRealtime()
            val lockRemainingMs = pinLockedUntilElapsedMs - nowElapsed
            if (lockRemainingMs > 0L) {
                val secs = ((lockRemainingMs + 999L) / 1000L).coerceAtLeast(1L)
                errorLabel.text = "Too many wrong PIN attempts. Wait ${secs}s"
                errorLabel.setTextColor(Color.parseColor("#DC2F3C"))
                return
            }
            if (enteredPin.length >= 4) return
            enteredPin += digit
            refreshDots()
            if (enteredPin.length == 4) {
                val (parentId, pinHash) = preferences.resolveEffectiveParentAuthPair()
                val valid = if (pinHash.isNotBlank() && parentId.isNotBlank()) {
                    PinHasher.verifyPin(enteredPin, parentId, pinHash)
                } else {
                    false
                }
                if (valid) {
                    failedPinAttempts = 0
                    pinLockedUntilElapsedMs = 0L
                    onPinUnlocked()
                } else {
                    failedPinAttempts++
                    refreshDots(isError = true)
                    if (failedPinAttempts >= MAX_PIN_ATTEMPTS_BEFORE_COOLDOWN) {
                        pinLockedUntilElapsedMs = nowElapsed + PIN_COOLDOWN_MS
                        errorLabel.text = "Too many attempts. Locked for 30s"
                        onPinBruteForceAttempt?.invoke(failedPinAttempts)
                    } else {
                        errorLabel.text = "Incorrect $pinLabel"
                    }
                    errorLabel.setTextColor(Color.parseColor("#DC2F3C"))
                    enteredPin = ""
                    dotsRow.postDelayed({
                        if (dotsRow.isAttachedToWindow) {
                            refreshDots(isError = false)
                        }
                    }, 450L)
                }
            } else {
                errorLabel.text = "Enter 4-digit $pinLabel"
                errorLabel.setTextColor(mutedText)
            }
        }

        val keypadRowsLayout = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val keyRows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("CLR", "0", "⌫")
        )
        for (rowKeys in keyRows) {
            val rowLayout = LinearLayout(appContext).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            for (key in rowKeys) {
                val isActionKey = key == "CLR" || key == "⌫"
                val keyBg = StateListDrawable().apply {
                    addState(
                        intArrayOf(android.R.attr.state_pressed),
                        roundedDrawable(
                            fillColor = indigoBg,
                            strokeColor = Color.TRANSPARENT,
                            strokeWidthPx = 0,
                            cornerRadiusPx = dp(20).toFloat()
                        )
                    )
                    addState(
                        intArrayOf(),
                        roundedDrawable(
                            fillColor = if (isActionKey) Color.TRANSPARENT else fieldSurface,
                            strokeColor = Color.TRANSPARENT,
                            strokeWidthPx = 0,
                            cornerRadiusPx = dp(20).toFloat()
                        )
                    )
                }
                val keyBtn = TextView(appContext).apply {
                    text = key
                    setTextColor(if (isActionKey) mutedText else primaryText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (key == "CLR") 13.5f else 22f)
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    background = keyBg
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        when (key) {
                            "CLR" -> {
                                enteredPin = ""
                                errorLabel.text = "Enter 4-digit $pinLabel"
                                errorLabel.setTextColor(mutedText)
                                refreshDots()
                            }
                            "⌫" -> {
                                if (enteredPin.isNotEmpty()) {
                                    enteredPin = enteredPin.dropLast(1)
                                    errorLabel.text = "Enter 4-digit $pinLabel"
                                    errorLabel.setTextColor(mutedText)
                                    refreshDots()
                                }
                            }
                            else -> onDigitPressed(key)
                        }
                    }
                }
                val kp = LinearLayout.LayoutParams(dp(80), dp(54)).apply {
                    setMargins(dp(5), dp(4), dp(5), dp(4))
                }
                rowLayout.addView(keyBtn, kp)
            }
            keypadRowsLayout.addView(
                rowLayout,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        pinContainer.addView(
            keypadRowsLayout,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        card.addView(
            pinContainer,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        togglePinButton?.setOnClickListener {
            hideSoftKeyboard(root)
            pinContainer.visibility = if (pinContainer.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        // The phone's fingerprint belongs to whoever uses this phone, so it can stand in for a
        // Personal PIN but never for a Parent PIN on a child's device.
        if (preferences.isPersonalUse()) {
            val fingerprintButton = TextView(appContext).apply {
                text = "Use fingerprint"
                setTextColor(primaryText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                gravity = Gravity.CENTER
                minHeight = dp(54)
                background = roundedDrawable(
                    fillColor = indigoBg,
                    strokeColor = Color.TRANSPARENT,
                    strokeWidthPx = 0,
                    cornerRadiusPx = dp(18).toFloat()
                )
                setPadding(dp(18), dp(12), dp(18), dp(12))
                setOnClickListener {
                    FingerprintGateActivity.launch(appContext) {
                        failedPinAttempts = 0
                        pinLockedUntilElapsedMs = 0L
                        onPinUnlocked()
                    }
                }
            }
            card.addView(
                fingerprintButton,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(8) }
            )
        }

        if (showReturnHomeButton) {
            val homeButton = TextView(appContext).apply {
                text = returnHomeLabel
                setTextColor(indigo)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                gravity = Gravity.CENTER
                minHeight = dp(54)
                setOnClickListener { onReturnHome() }
            }
            card.addView(
                homeButton,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(6) }
            )
        }

        val scrollContainer = ScrollView(appContext).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val scrollInner = FrameLayout(appContext)
        val cardParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        )
        listOf(root, scrollContainer, scrollInner).forEach {
            it.clipChildren = false
            it.clipToPadding = false
        }
        // Never start invisible: if the system skips the animation only the background would be left.
        card.translationY = if (mode == LockOverlayMode.STUDY_CONTENT_PAUSED) dp(6).toFloat() else dp(12).toFloat()
        applyAppFont(card)
        appFont(R.font.jakarta_extrabold)?.let { titleView.typeface = it }
        scrollInner.addView(card, cardParams)
        scrollContainer.addView(
            scrollInner,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(
            scrollContainer,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        card.animate()
            .translationY(0f)
            .setDuration(if (mode == LockOverlayMode.STUDY_CONTENT_PAUSED) 120L else 260L)
            .setInterpolator(PathInterpolator(0.2f, 0f, 0f, 1f))
            .start()
        return root
    }

    /** The same font as the app. Falls back to the phone's own if it cannot be read. */
    private fun appFont(id: Int): Typeface? =
        runCatching { ResourcesCompat.getFont(appContext, id) }.getOrNull()

    private fun applyAppFont(view: View) {
        when (view) {
            is TextView -> {
                val font = if (view.typeface?.isBold == true) R.font.jakarta_bold else R.font.jakarta_medium
                appFont(font)?.let { view.typeface = it }
            }
            is ViewGroup -> for (i in 0 until view.childCount) applyAppFont(view.getChildAt(i))
        }
    }

    private fun roundedDrawable(
        fillColor: Int,
        strokeColor: Int,
        strokeWidthPx: Int,
        cornerRadiusPx: Float
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            cornerRadius = cornerRadiusPx
            if (strokeWidthPx > 0) {
                setStroke(strokeWidthPx, strokeColor)
            }
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            appContext.resources.displayMetrics
        ).toInt()
    }

    companion object {
        private const val MAX_PIN_ATTEMPTS_BEFORE_COOLDOWN = 5
        private const val PIN_COOLDOWN_MS = 30_000L
    }
}

/** Light indigo waves. Opaque, so nothing of the app or Home screen shows through. */
private class LockBackdrop : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        canvas.drawColor(LockBackdropStyle.BASE)
        LockBackdropStyle.WAVES.forEach { (color, top) -> wave(canvas, color, top) }
    }

    private fun wave(canvas: Canvas, color: Int, top: Float) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        paint.color = color
        canvas.drawPath(Path().apply {
            moveTo(0f, h * top)
            cubicTo(w * 0.35f, h * (top - 0.13f), w * 0.72f, h * (top + 0.16f), w, h * (top - 0.02f))
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }, paint)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
