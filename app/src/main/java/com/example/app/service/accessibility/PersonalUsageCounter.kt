package com.example.app.service.accessibility

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.PowerManager
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import com.example.app.data.local.AppPreferences
import com.example.app.data.local.DailyUsageDao
import com.example.app.di.AppContainer
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.PermissionRetentionPolicy
import com.example.app.domain.model.SocialApp
import com.example.app.domain.model.SocialAppCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@OptIn(ExperimentalCoroutinesApi::class)
internal class PersonalUsageCounter(
    private val service: AccessibilityService,
    private val container: AppContainer
) {
    private val prefs = container.preferences
    private val power = service.getSystemService(PowerManager::class.java)
    private val keyguard = service.getSystemService(KeyguardManager::class.java)
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private var bubble: Bubble? = null

    suspend fun observe(foregroundPackage: Flow<String>, isReelsApp: (String) -> Boolean) {
        combine(prefs.roleFlow, prefs.personalUsageCounterEnabled, foregroundPackage) { role, enabled, pkg ->
            pkg.takeIf { role == AppRole.PERSONAL && enabled && it.isNotBlank() &&
                it != service.packageName && !AntiTamperDetector.isTamperSurfacePackage(it) &&
                !AntiTamperDetector.isLauncherPackage(it) }
        }.distinctUntilChanged().collectLatest { pkg ->
            withContext(Dispatchers.Main.immediate) { hide() }
            if (pkg == null) return@collectLatest

            val db = container.database
            val countsReels = isReelsApp(pkg)
            db.policyDao().observePolicy().map { policy ->
                val isPersonalProtected = policy?.parentId == "personal" &&
                    policy.protectionEnabled &&
                    policy.childSetupComplete
                val hasAppTimeLimit = policy?.toDomain()?.dailyAppTimeLimit(pkg) != null
                PermissionRetentionPolicy.shouldShowPersonalFloatingCounter(
                    isPersonalProtected = isPersonalProtected,
                    isReelsTrackingApp = countsReels,
                    hasExplicitAppTimeLimit = hasAppTimeLimit
                )
            }.distinctUntilChanged().collectLatest policyChanged@ { active ->
                if (!active) {
                    withContext(Dispatchers.Main.immediate) { hide() }
                    return@policyChanged
                }
                val name = container.usageStatsCollector.resolveAppLabel(pkg)
                val canonical = SocialAppCatalog.canonicalPackageFor(pkg)
                combine(
                    observeValue(canonical, countsReels, db.dailyUsageDao()),
                    prefs.personalUsageCounterOpacity,
                    ::Pair
                ).collect { (value, opacity) ->
                    withContext(Dispatchers.Main.immediate) {
                        if (value == null || !canShow()) hide() else show(pkg, name, value, countsReels, opacity)
                    }
                }
            }
        }
    }

    private fun canShow(): Boolean = prefs.isPersonalUse() && prefs.personalUsageCounterEnabled.value &&
        prefs.isChildSetupComplete() && prefs.isProtectionEnabled() && power?.isInteractive == true &&
        keyguard?.isKeyguardLocked != true && !container.overlayLockManager.isShowing()

    private fun observeValue(pkg: String, reels: Boolean, usageDao: DailyUsageDao): Flow<String?> =
        ticks(1_000L).map { if (canShow()) AppPreferences.todayDateKey() else null }
            .distinctUntilChanged()
            .flatMapLatest { date ->
                when {
                    date == null -> flowOf(null)
                    reels -> usageDao.observeByDate(date).map { (it?.perAppReelsMap()?.get(pkg) ?: 0).toString() }
                    else -> ticks(5_000L).map {
                        val collector = container.usageStatsCollector
                        if (collector.hasUsageAccessPermission()) {
                            formatCounterTime(collector.collectTodayScreenTime().packageUsageMs[pkg] ?: 0L)
                        } else {
                            null
                        }
                    }
                }
            }.distinctUntilChanged()

    private fun ticks(intervalMs: Long) = flow {
        while (true) {
            emit(Unit)
            delay(intervalMs)
        }
    }

    fun hide() {
        bubble?.close()
        bubble = null
    }

    private fun show(pkg: String, name: String, value: String, reels: Boolean, opacity: Int) {
        val current = bubble ?: Bubble(pkg, name).also { bubble = it }
        current.update(value, reels, opacity)
    }

    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).roundToInt()

    private fun toDp(value: Int) = (value / service.resources.displayMetrics.density).roundToInt()

    @Suppress("DEPRECATION")
    private fun overlayArea(): Point {
        val manager = windowManager ?: return Point()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = manager.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            return Point(metrics.bounds.width() - insets.left - insets.right, metrics.bounds.height() - insets.top - insets.bottom)
        }
        return Point().also { manager.defaultDisplay.getSize(it) }
    }

    private fun overlayParams(width: Int, height: Int, title: String) = WindowManager.LayoutParams(
        width, height, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT
    ).apply { setTitle(title) }

    private inner class Bubble(pkg: String, private val appName: String) {
        private val accent = personalCounterAccent(pkg)
        private val diameter = dp(48)
        private val extraWidth = dp(38)
        private val margin = dp(8)
        private val dropPadding = dp(12)
        private val closeSize = dp(58)
        private val closeBottom = dp(24)
        private fun counterLabel() = AppCompatTextView(service).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(dp(4), 0, dp(4), 0)
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 8, 16, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(accent)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        private fun bubbleBackground() = GradientDrawable().apply {
            setColor(0xFF132037.toInt())
            setStroke(dp(1), accent)
            cornerRadius = diameter / 2f
        }
        private val count = counterLabel()
        private val dragLabel = counterLabel().apply { background = bubbleBackground() }
        private val icon = ImageView(service).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageDrawable(runCatching { service.packageManager.getApplicationIcon(pkg) }
                .getOrElse { service.packageManager.defaultActivityIcon })
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            alpha = 0f
        }
        private val root = object : FrameLayout(service) {
            override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(info)
                info.className = Button::class.java.name
            }
        }.apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            background = bubbleBackground()
            clipToOutline = true
            addView(icon, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.LEFT or Gravity.CENTER_VERTICAL).apply {
                leftMargin = dp(10)
            })
            addView(count, FrameLayout.LayoutParams(diameter, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.RIGHT))
        }
        private val initialPosition = prefs.getPersonalUsageCounterPosition()
        private var right = dp(initialPosition.first)
        private var top = dp(initialPosition.second)
        private val windowParams = overlayParams(diameter, diameter, "ShieldGuard floating counter").apply {
            gravity = Gravity.TOP or Gravity.RIGHT
        }
        private fun closeLabel() = TextView(service).apply {
            text = "×"
            textSize = 32f
            gravity = Gravity.CENTER
        }
        private val closeTarget = closeLabel().apply {
            contentDescription = "Close floating counter"
            setOnClickListener { dismissCounter() }
            addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                view.getLocationOnScreen(closeTargetLocation)
                val (x, y) = closeTargetLocation
                closeTargetBounds.set(x, y, x + view.width, y + view.height)
                closeTargetBounds.inset(-dropPadding, -dropPadding)
            }
        }
        private val dragTarget = closeLabel().apply { visibility = View.INVISIBLE }
        private val closeTargetParams = overlayParams(closeSize, closeSize, "ShieldGuard counter close target").apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = closeBottom
        }
        private val touchSlop = ViewConfiguration.get(service).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var startRight = 0
        private var startTop = 0
        private var held = false
        private var dragging = false
        private var dropHovered = false
        private var dragArea: Point? = null
        private val closeTargetLocation = IntArray(2)
        private val closeTargetBounds = Rect()
        private val dragTargetBounds = Rect()
        private var dragWindow: FrameLayout? = null
        private var dragPreviewVisible = false
        private var widgetAlpha = 1f
        private var expansion = 0f
        private var addedToWindow = false
        private var animator: ValueAnimator? = null
        private val collapse = Runnable { animateExpansion(0f) }
        private val startHold = Runnable { root.performLongClick() }
        private val hideCloseTarget = Runnable { removeCloseTarget() }
        private val preparePreview = Runnable { prepareDragWindow() }
        private val revealCounter = Runnable { revealAfterDrag() }
        private val scheduleReveal = Runnable { root.postOnAnimation(revealCounter) }

        init {
            root.setOnClickListener {
                root.removeCallbacks(collapse)
                animateExpansion(1f)
                root.postDelayed(collapse, 3_000L)
            }
            root.setOnLongClickListener {
                held = true
                showCloseTarget()
                root.postDelayed(hideCloseTarget, 4_000L)
                true
            }
            root.setOnTouchListener { _, event -> handleTouch(event) }
        }

        fun update(value: String, reels: Boolean, opacity: Int) {
            widgetAlpha = opacity / 100f
            root.alpha = if (dragPreviewVisible) 0f else widgetAlpha
            if (count.text.toString() != value) {
                count.text = value
                dragLabel.text = value
                val metric = if (reels) "$value Reels" else value
                root.contentDescription = "$appName, $metric today. Tap for app icon. Hold to move or close."
            }
            if (dragPreviewVisible) dragLabel.alpha = widgetAlpha else applyExpansion()
            if (!addedToWindow && windowManager != null) {
                runCatching { windowManager.addView(root, windowParams) }
                    .onSuccess {
                        addedToWindow = true
                        root.postOnAnimation(preparePreview)
                    }
                    .onFailure {
                        Log.w("PersonalUsageCounter", "Unable to attach the counter window", it)
                        hide()
                    }
            }
        }

        private fun handleTouch(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    revealAfterDrag()
                    downX = event.rawX
                    downY = event.rawY
                    startRight = windowParams.x
                    startTop = windowParams.y
                    held = false
                    dragging = false
                    root.removeCallbacks(hideCloseTarget)
                    root.postDelayed(startHold, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && (kotlin.math.abs(dx) > touchSlop || kotlin.math.abs(dy) > touchSlop)) {
                        dragging = true
                        dragArea = overlayArea()
                        root.removeCallbacks(startHold)
                        root.removeCallbacks(hideCloseTarget)
                        root.removeCallbacks(collapse)
                        animator?.cancel()
                        expansion = 0f
                        startDragWindow()
                    }
                    if (dragging) {
                        moveDrag(dx, dy)
                        val hovered = overCloseTarget(event)
                        if (hovered != dropHovered) {
                            dropHovered = hovered
                            updateCloseTargetStyle()
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    root.removeCallbacks(startHold)
                    if (dragging) {
                        dragging = false
                        if (overCloseTarget(event)) {
                            dismissCounter()
                        } else {
                            moveDrag(event.rawX - downX, event.rawY - downY)
                            finishDrag()
                            right = windowParams.x
                            top = windowParams.y
                            prefs.setPersonalUsageCounterPosition(toDp(right), toDp(top))
                            removeCloseTarget()
                        }
                    } else if (!held) {
                        removeCloseTarget()
                        root.performClick()
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    root.removeCallbacks(startHold)
                    if (dragging) {
                        dragging = false
                        right = startRight
                        top = startTop
                        if (dragPreviewVisible) {
                            dragLabel.translationX = -right.toFloat()
                            dragLabel.translationY = top.toFloat()
                        }
                        finishDrag()
                    }
                    removeCloseTarget()
                }
            }
            return true
        }

        private fun prepareDragWindow() {
            if (dragWindow != null || !addedToWindow) return
            val manager = windowManager ?: return
            val host = FrameLayout(service).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                dragLabel.visibility = View.INVISIBLE
                addView(dragLabel, FrameLayout.LayoutParams(diameter, diameter, Gravity.TOP or Gravity.RIGHT))
                addView(dragTarget, FrameLayout.LayoutParams(closeSize, closeSize, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                    bottomMargin = closeBottom
                })
                dragTarget.addOnLayoutChangeListener(dragTargetLayoutListener)
            }
            val params = overlayParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                "ShieldGuard counter drag preview"
            ).apply {
                flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
            }
            runCatching { manager.addView(host, params) }
                .onSuccess { dragWindow = host }
                .onFailure {
                    dragTarget.removeOnLayoutChangeListener(dragTargetLayoutListener)
                    host.removeAllViews()
                }
        }

        private val dragTargetLayoutListener = View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            view.getLocationOnScreen(closeTargetLocation)
            val (x, y) = closeTargetLocation
            dragTargetBounds.set(x, y, x + view.width, y + view.height)
            dragTargetBounds.inset(-dropPadding, -dropPadding)
        }

        private fun startDragWindow() {
            prepareDragWindow()
            if (dragWindow == null) {
                showCloseTarget()
                return
            }
            // Keep the touchable window anchored. The already attached preview just changes translation.
            removeCloseTarget()
            dragPreviewVisible = true
            dragLabel.alpha = widgetAlpha
            dragLabel.visibility = View.VISIBLE
            dragTarget.visibility = View.VISIBLE
            updateCloseTargetStyle()
            root.alpha = 0f
        }

        private fun moveDrag(dx: Float, dy: Float) {
            val area = dragArea ?: return
            right = (startRight - dx.roundToInt()).coerceIn(margin, (area.x - diameter - margin).coerceAtLeast(margin))
            top = (startTop + dy.roundToInt()).coerceIn(margin, (area.y - diameter - margin).coerceAtLeast(margin))
            if (dragPreviewVisible) {
                dragLabel.translationX = -right.toFloat()
                dragLabel.translationY = top.toFloat()
            } else {
                applyExpansion()
            }
        }

        private fun finishDrag() {
            applyExpansion()
            dragArea = null
            dragTarget.visibility = View.INVISIBLE
            if (dragPreviewVisible) root.postOnAnimation(scheduleReveal)
        }

        private fun revealAfterDrag() {
            root.removeCallbacks(scheduleReveal)
            root.removeCallbacks(revealCounter)
            if (!dragPreviewVisible) return
            dragPreviewVisible = false
            dragLabel.visibility = View.INVISIBLE
            root.alpha = widgetAlpha
        }

        private fun removeDragWindow() {
            val host = dragWindow ?: return
            dragWindow = null
            dragTarget.removeOnLayoutChangeListener(dragTargetLayoutListener)
            runCatching { windowManager?.removeViewImmediate(host) }
            host.removeAllViews()
        }

        private fun showCloseTarget() {
            updateCloseTargetStyle()
            if (closeTarget.parent == null) runCatching { windowManager?.addView(closeTarget, closeTargetParams) }
        }

        private fun updateCloseTargetStyle() {
            val color = if (dropHovered) 0xFFFF8D98.toInt() else Color.WHITE
            val label = if (dragPreviewVisible) dragTarget else closeTarget
            label.setTextColor(color)
            label.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (dropHovered) 0xFF642536.toInt() else 0xEB20263B.toInt())
                setStroke(dp(1), color)
            }
        }

        private fun overCloseTarget(event: MotionEvent): Boolean {
            val bounds = if (dragPreviewVisible) dragTargetBounds else closeTargetBounds
            return bounds.contains(event.rawX.roundToInt(), event.rawY.roundToInt())
        }

        private fun removeCloseTarget() {
            root.removeCallbacks(hideCloseTarget)
            if (closeTarget.parent != null) runCatching { windowManager?.removeViewImmediate(closeTarget) }
            closeTargetBounds.setEmpty()
            dropHovered = false
        }

        private fun dismissCounter() {
            prefs.setPersonalUsageCounterEnabled(false)
            hide()
        }

        private fun applyExpansion() {
            icon.alpha = ((expansion - 0.4f) / 0.6f).coerceIn(0f, 1f)
            val width = diameter + (extraWidth * expansion).roundToInt()
            val area = dragArea ?: overlayArea()
            val x = right.coerceIn(margin, (area.x - width - margin).coerceAtLeast(margin))
            val y = top.coerceIn(margin, (area.y - diameter - margin).coerceAtLeast(margin))
            if (windowParams.width == width && windowParams.x == x && windowParams.y == y) return
            windowParams.width = width
            windowParams.x = x
            windowParams.y = y
            if (addedToWindow) runCatching { windowManager?.updateViewLayout(root, windowParams) }
        }

        private fun animateExpansion(target: Float) {
            animator?.cancel()
            animator = ValueAnimator.ofFloat(expansion, target).apply {
                duration = 200L
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    expansion = it.animatedValue as Float
                    applyExpansion()
                }
                start()
            }
        }

        fun close() {
            root.removeCallbacks(collapse)
            root.removeCallbacks(startHold)
            root.removeCallbacks(preparePreview)
            root.removeCallbacks(scheduleReveal)
            root.removeCallbacks(revealCounter)
            removeCloseTarget()
            removeDragWindow()
            animator?.cancel()
            if (addedToWindow) runCatching { windowManager?.removeViewImmediate(root) }
            addedToWindow = false
        }
    }
}

private fun formatCounterTime(millis: Long): String {
    val seconds = millis / 1_000
    val minutes = seconds / 60
    return when {
        minutes >= 60 -> "${minutes / 60}h ${minutes % 60}m"
        minutes > 0 -> "${minutes}m"
        else -> "${seconds}s"
    }
}

private fun personalCounterAccent(pkg: String): Int = when (val app = SocialAppCatalog.findByPackage(pkg)) {
    SocialApp.INSTAGRAM -> 0xFFFFA65D.toInt()
    SocialApp.FACEBOOK -> 0xFF77AEFF.toInt()
    SocialApp.TELEGRAM -> 0xFF75DCFF.toInt()
    else -> ColorUtils.blendARGB(app?.accentHex?.toInt() ?: 0xFFA19AFF.toInt(), Color.WHITE, 0.22f)
}
