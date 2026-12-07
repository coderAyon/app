package com.example.app.service.monitor

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.PinHasher

enum class LockOverlayMode {
    DEVICE_LOCKED,
    BOOT_PIN_REQUIRED,
    REELS_LIMIT_REACHED,
    APP_BLOCKED,
    MINDFUL_BREAK,
    TAMPER_PIN_PROMPT,
    BROWSER_BLOCKED;

    fun isMandatoryLock(): Boolean = this == DEVICE_LOCKED || this == BOOT_PIN_REQUIRED
}

class OverlayLockManager(
    private val context: Context,
    private val preferences: AppPreferences
) {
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
    private var activeOverlayTargetKey: String = ""

    @Volatile
    private var failedPinAttempts: Int = 0

    @Volatile
    private var pinLockedUntilElapsedMs: Long = 0L

    @Volatile
    var onPinBruteForceAttempt: ((Int) -> Unit)? = null

    fun isShowing(): Boolean = synchronized(stateLock) {
        rootOverlayView != null || pendingMode != null
    }

    fun currentMode(): LockOverlayMode? = synchronized(stateLock) {
        activeMode ?: pendingMode
    }

    fun isMandatoryLockActive(): Boolean = synchronized(stateLock) {
        (activeMode ?: pendingMode)?.isMandatoryLock() == true
    }

    fun showDeviceLocked(
        subtitleOverride: String? = null,
        onEmergencyUnlocked: () -> Unit
    ) {
        showInternal(
            mode = LockOverlayMode.DEVICE_LOCKED,
            badgeText = if (subtitleOverride != null) "SCHEDULED LOCK" else "REMOTE LOCK ACTIVE",
            headline = "Device Locked by Parent",
            subtitle = subtitleOverride
                ?: "Your parent has remotely locked this phone. Enter the 4-digit Parent PIN for emergency unlock.",
            showReturnHomeButton = false,
            showBonusRequestButton = false,
            onReturnHome = {},
            onRequestBonusReels = {},
            onPinUnlocked = onEmergencyUnlocked
        )
    }

    fun showBootPinRequired(onPinVerified: () -> Unit) {
        showInternal(
            mode = LockOverlayMode.BOOT_PIN_REQUIRED,
            badgeText = "POST-RESTART SECURITY LOCK",
            headline = "Device Restarted — Shield PIN Required",
            subtitle = "ShieldGuard requires the 4-digit Parent PIN after restarting or powering on this paired phone.",
            showReturnHomeButton = false,
            showBonusRequestButton = false,
            expandPinByDefault = true,
            onReturnHome = {},
            onRequestBonusReels = {},
            onPinUnlocked = onPinVerified
        )
    }

    fun showReelsLimitReached(
        reelsLimit: Int,
        dailyCount: Int,
        onReturnHome: () -> Unit,
        onRequestBonusReels: () -> Unit,
        onParentOverride: () -> Unit
    ) {
        showInternal(
            mode = LockOverlayMode.REELS_LIMIT_REACHED,
            badgeText = "DAILY WELLBEING LIMIT",
            headline = "Daily Limit of $reelsLimit Reels Reached",
            subtitle = "You watched $dailyCount of $reelsLimit short videos today. Take a break or ask your parent for extra Reels.",
            showReturnHomeButton = true,
            showBonusRequestButton = true,
            onReturnHome = onReturnHome,
            onRequestBonusReels = onRequestBonusReels,
            onPinUnlocked = onParentOverride
        )
    }

    fun showMindfulBreak(
        untilMs: Long,
        onReturnHome: () -> Unit,
        onParentOverride: () -> Unit
    ) {
        val minsLeft = (((untilMs - System.currentTimeMillis()).coerceAtLeast(60_000L)) / 60_000L)
            .coerceAtLeast(1L)
        showInternal(
            mode = LockOverlayMode.MINDFUL_BREAK,
            badgeText = "SMART DOOMSCROLL GUARD",
            headline = "Take a ${minsLeft}-Minute Mindful Break",
            subtitle = "You scrolled through 20+ short videos rapidly. Pause for $minsLeft min to reset your focus, or verify Parent PIN.",
            showReturnHomeButton = true,
            showBonusRequestButton = false,
            onReturnHome = onReturnHome,
            onRequestBonusReels = {},
            onPinUnlocked = onParentOverride
        )
    }

    fun showAppBlocked(
        appName: String,
        studyModeActive: Boolean,
        onReturnHome: () -> Unit,
        onRequestBonusReels: () -> Unit,
        onParentOverride: () -> Unit
    ) {
        val reason = if (studyModeActive) {
            "Study Mode is active. Social media apps are paused until Study Mode is turned off."
        } else {
            "Your parent has temporarily locked access to $appName."
        }
        showInternal(
            mode = LockOverlayMode.APP_BLOCKED,
            targetKey = "APP_BLOCKED:$appName:$studyModeActive",
            badgeText = if (studyModeActive) "STUDY MODE ACTIVE" else "APP LOCKED",
            headline = "$appName Locked by Parent",
            subtitle = reason,
            showReturnHomeButton = true,
            showBonusRequestButton = false,
            expandPinByDefault = false,
            returnHomeLabel = "Return to Home",
            onReturnHome = onReturnHome,
            onRequestBonusReels = onRequestBonusReels,
            onPinUnlocked = onParentOverride
        )
    }

    fun showTamperPinPrompt(
        actionLabel: String,
        onReturnHome: () -> Unit,
        onPinVerified: () -> Unit
    ) {
        showInternal(
            mode = LockOverlayMode.TAMPER_PIN_PROMPT,
            targetKey = "TAMPER:$actionLabel",
            badgeText = "PARENT PIN REQUIRED",
            headline = "Protection Locked",
            subtitle = "Enter the 4-digit Parent PIN to unlock $actionLabel (3-minute parent access). Without the PIN, uninstall and clear data remain locked.",
            showReturnHomeButton = true,
            showBonusRequestButton = false,
            expandPinByDefault = true,
            returnHomeLabel = "Cancel & Return Home",
            onReturnHome = onReturnHome,
            onRequestBonusReels = {},
            onPinUnlocked = onPinVerified
        )
    }

    fun showBrowserBlocked(
        blockedTarget: String,
        isAdultContent: Boolean,
        onReturnHome: () -> Unit,
        onParentOverride: () -> Unit
    ) {
        val cleanTarget = blockedTarget.take(64)
        showInternal(
            mode = LockOverlayMode.BROWSER_BLOCKED,
            targetKey = "BROWSER:$cleanTarget",
            badgeText = if (isAdultContent) "SAFE BROWSING GUARD" else "WEBSITE RESTRICTED",
            headline = if (isAdultContent) "Adult Content Blocked" else "Site Blocked by Parent",
            subtitle = if (isAdultContent) {
                "Safe browsing & incognito guard blocked \"$cleanTarget\". Ask your parent if you need help."
            } else {
                "\"$cleanTarget\" is blocked under your parent's web safety rules."
            },
            showReturnHomeButton = true,
            showBonusRequestButton = false,
            expandPinByDefault = false,
            returnHomeLabel = "Close & Return Home",
            onReturnHome = onReturnHome,
            onRequestBonusReels = {},
            onPinUnlocked = onParentOverride
        )
    }

    fun hideOverlay() {
        synchronized(stateLock) {
            pendingMode = null
        }
        mainHandler.post {
            val view = synchronized(stateLock) {
                val existing = rootOverlayView
                rootOverlayView = null
                activeMode = null
                pendingMode = null
                activeOverlayTargetKey = ""
                existing
            } ?: return@post
            runCatching { windowManager.removeViewImmediate(view) }
        }
    }

    private fun showInternal(
        mode: LockOverlayMode,
        badgeText: String,
        headline: String,
        subtitle: String,
        showReturnHomeButton: Boolean,
        showBonusRequestButton: Boolean,
        expandPinByDefault: Boolean = false,
        returnHomeLabel: String = "Return to Home",
        targetKey: String = mode.name,
        onReturnHome: () -> Unit,
        onRequestBonusReels: () -> Unit,
        onPinUnlocked: () -> Unit
    ) {
        synchronized(stateLock) {
            val existingMode = activeMode ?: pendingMode
            if (existingMode == LockOverlayMode.DEVICE_LOCKED && mode != LockOverlayMode.DEVICE_LOCKED) {
                return
            }
            if (existingMode == LockOverlayMode.BOOT_PIN_REQUIRED && !mode.isMandatoryLock()) {
                return
            }
            pendingMode = mode
        }

        mainHandler.post {
            if (!Settings.canDrawOverlays(appContext)) {
                synchronized(stateLock) { pendingMode = null }
                return@post
            }
            val shouldAbort = synchronized(stateLock) {
                val cur = activeMode
                if (cur == LockOverlayMode.DEVICE_LOCKED && mode != LockOverlayMode.DEVICE_LOCKED) {
                    true
                } else if (cur == LockOverlayMode.BOOT_PIN_REQUIRED && !mode.isMandatoryLock()) {
                    true
                } else {
                    rootOverlayView != null && cur == mode && activeOverlayTargetKey == targetKey
                }
            }
            if (shouldAbort) {
                synchronized(stateLock) {
                    if (pendingMode == mode && activeMode != mode) pendingMode = null
                }
                return@post
            }

            synchronized(stateLock) {
                rootOverlayView?.let { old ->
                    runCatching { windowManager.removeViewImmediate(old) }
                    rootOverlayView = null
                }
            }

            val view = buildOverlayView(
                badgeText = badgeText,
                headline = headline,
                subtitle = subtitle,
                showReturnHomeButton = showReturnHomeButton,
                showBonusRequestButton = showBonusRequestButton,
                expandPinByDefault = expandPinByDefault,
                returnHomeLabel = returnHomeLabel,
                onReturnHome = {
                    hideOverlay()
                    onReturnHome()
                    navigateHomeFallback()
                },
                onRequestBonusReels = onRequestBonusReels,
                onPinUnlocked = {
                    hideOverlay()
                    onPinUnlocked()
                }
            )

            val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_SYSTEM_ALERT
            }

            val flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_SECURE

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                windowType,
                flags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
            }

            runCatching {
                windowManager.addView(view, params)
                synchronized(stateLock) {
                    rootOverlayView = view
                    activeMode = mode
                    pendingMode = null
                    activeOverlayTargetKey = targetKey
                }
            }.onFailure {
                synchronized(stateLock) { pendingMode = null }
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
        badgeText: String,
        headline: String,
        subtitle: String,
        showReturnHomeButton: Boolean,
        showBonusRequestButton: Boolean,
        expandPinByDefault: Boolean,
        returnHomeLabel: String,
        onReturnHome: () -> Unit,
        onRequestBonusReels: () -> Unit,
        onPinUnlocked: () -> Unit
    ): View {
        val root = object : FrameLayout(appContext) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                return when (event.keyCode) {
                    KeyEvent.KEYCODE_BACK,
                    KeyEvent.KEYCODE_APP_SWITCH,
                    KeyEvent.KEYCODE_MENU -> true
                    else -> super.dispatchKeyEvent(event)
                }
            }
        }.apply {
            setBackgroundColor(Color.parseColor("#F50F172A"))
            isFocusable = true
            isFocusableInTouchMode = true
            requestFocus()
            setPadding(dp(20), dp(32), dp(20), dp(32))
        }

        val card = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedDrawable(
                fillColor = Color.parseColor("#1E293B"),
                strokeColor = Color.parseColor("#334155"),
                strokeWidthPx = dp(1),
                cornerRadiusPx = dp(24).toFloat()
            )
            setPadding(dp(24), dp(28), dp(24), dp(24))
        }

        val badge = TextView(appContext).apply {
            text = badgeText
            setTextColor(Color.parseColor("#FCA5A5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
            background = roundedDrawable(
                fillColor = Color.parseColor("#3B1722"),
                strokeColor = Color.parseColor("#EF4444"),
                strokeWidthPx = dp(1),
                cornerRadiusPx = dp(50).toFloat()
            )
            setPadding(dp(14), dp(6), dp(14), dp(6))
        }
        card.addView(badge)

        val titleView = TextView(appContext).apply {
            text = headline
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(8))
        }
        card.addView(titleView)

        val subtitleView = TextView(appContext).apply {
            text = subtitle
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setLineSpacing(dp(3).toFloat(), 1.0f)
            setPadding(0, 0, 0, dp(20))
        }
        card.addView(subtitleView)

        if (showReturnHomeButton) {
            val homeButton = TextView(appContext).apply {
                text = returnHomeLabel
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                gravity = Gravity.CENTER
                background = roundedDrawable(
                    fillColor = Color.parseColor("#4F46E5"),
                    strokeColor = Color.TRANSPARENT,
                    strokeWidthPx = 0,
                    cornerRadiusPx = dp(14).toFloat()
                )
                setPadding(dp(20), dp(14), dp(20), dp(14))
                setOnClickListener { onReturnHome() }
            }
            val btnParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
            card.addView(homeButton, btnParams)
        }

        if (showBonusRequestButton) {
            var alreadySent = false
            val requestBtn = TextView(appContext).apply {
                text = "Ask Parent for +15 Bonus Reels"
                setTextColor(Color.parseColor("#10B981"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                gravity = Gravity.CENTER
                background = roundedDrawable(
                    fillColor = Color.parseColor("#064E3B"),
                    strokeColor = Color.parseColor("#10B981"),
                    strokeWidthPx = dp(1),
                    cornerRadiusPx = dp(14).toFloat()
                )
                setPadding(dp(18), dp(12), dp(18), dp(12))
                setOnClickListener {
                    if (!alreadySent) {
                        alreadySent = true
                        text = "Request Sent to Parent"
                        onRequestBonusReels()
                    }
                }
            }
            val reqParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
            card.addView(requestBtn, reqParams)
        }

        val pinContainer = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = if (expandPinByDefault) View.VISIBLE else View.GONE
            setPadding(0, dp(8), 0, 0)
        }

        val togglePinButton = TextView(appContext).apply {
            text = when {
                expandPinByDefault -> "Parent PIN Verification"
                showReturnHomeButton -> "Parent Override (PIN)"
                else -> "Emergency Parent PIN Unlock"
            }
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = roundedDrawable(
                fillColor = Color.parseColor("#0F172A"),
                strokeColor = Color.parseColor("#475569"),
                strokeWidthPx = dp(1),
                cornerRadiusPx = dp(14).toFloat()
            )
            setPadding(dp(18), dp(13), dp(18), dp(13))
        }
        card.addView(
            togglePinButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        var enteredPin = ""
        val dotViews = ArrayList<View>(4)
        val dotsRow = LinearLayout(appContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(8))
        }
        repeat(4) {
            val dot = View(appContext).apply {
                background = roundedDrawable(
                    fillColor = Color.parseColor("#0F172A"),
                    strokeColor = Color.parseColor("#64748B"),
                    strokeWidthPx = dp(2),
                    cornerRadiusPx = dp(12).toFloat()
                )
            }
            val dotLp = LinearLayout.LayoutParams(dp(18), dp(18)).apply {
                marginStart = dp(8)
                marginEnd = dp(8)
            }
            dotViews.add(dot)
            dotsRow.addView(dot, dotLp)
        }
        pinContainer.addView(dotsRow)

        val errorLabel = TextView(appContext).apply {
            text = "Enter 4-digit Parent PIN"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(10))
        }
        pinContainer.addView(errorLabel)

        fun refreshDots(isError: Boolean = false) {
            dotViews.forEachIndexed { index, view ->
                val filled = index < enteredPin.length
                val fill = when {
                    isError -> Color.parseColor("#EF4444")
                    filled -> Color.parseColor("#4F46E5")
                    else -> Color.parseColor("#0F172A")
                }
                val stroke = when {
                    isError -> Color.parseColor("#EF4444")
                    filled -> Color.parseColor("#818CF8")
                    else -> Color.parseColor("#64748B")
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
                errorLabel.setTextColor(Color.parseColor("#EF4444"))
                return
            }
            if (enteredPin.length >= 4) return
            enteredPin += digit
            refreshDots()
            if (enteredPin.length == 4) {
                val parentId = preferences.getParentId()
                val pinHash = preferences.getParentPinHash()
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
                        errorLabel.text = "Incorrect Parent PIN"
                    }
                    errorLabel.setTextColor(Color.parseColor("#EF4444"))
                    enteredPin = ""
                    mainHandler.postDelayed({
                        refreshDots(isError = false)
                    }, 450L)
                }
            } else {
                errorLabel.text = "Enter 4-digit Parent PIN"
                errorLabel.setTextColor(Color.parseColor("#94A3B8"))
            }
        }

        val keypadGrid = GridLayout(appContext).apply {
            columnCount = 3
            rowCount = 4
            alignmentMode = GridLayout.ALIGN_BOUNDS
        }

        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "CLR", "0", "DEL")
        for (key in keys) {
            val keyBtn = TextView(appContext).apply {
                text = key
                setTextColor(
                    if (key == "CLR" || key == "DEL") Color.parseColor("#94A3B8")
                    else Color.parseColor("#F8FAFC")
                )
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (key.length > 1) 13f else 18f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                gravity = Gravity.CENTER
                background = roundedDrawable(
                    fillColor = Color.parseColor("#0F172A"),
                    strokeColor = Color.parseColor("#334155"),
                    strokeWidthPx = dp(1),
                    cornerRadiusPx = dp(14).toFloat()
                )
                setOnClickListener {
                    when (key) {
                        "CLR" -> {
                            enteredPin = ""
                            refreshDots()
                        }
                        "DEL" -> {
                            if (enteredPin.isNotEmpty()) {
                                enteredPin = enteredPin.dropLast(1)
                                refreshDots()
                            }
                        }
                        else -> onDigitPressed(key)
                    }
                }
            }
            val kp = GridLayout.LayoutParams().apply {
                width = dp(68)
                height = dp(48)
                setMargins(dp(6), dp(5), dp(6), dp(5))
            }
            keypadGrid.addView(keyBtn, kp)
        }
        pinContainer.addView(keypadGrid)
        card.addView(pinContainer)

        if (showReturnHomeButton || !expandPinByDefault) {
            togglePinButton.setOnClickListener {
                pinContainer.visibility = if (pinContainer.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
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
        card.alpha = 0f
        card.scaleX = 0.94f
        card.scaleY = 0.94f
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
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(180L)
            .start()
        return root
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
