package com.example.app.service.accessibility

import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.MAX_INSPECTED_DEPTH
import com.example.app.service.accessibility.GuardianAccessibilityService.Companion.MAX_INSPECTED_NODES

private const val OUTDATED_SOURCE_MS = 500L

/** Reads the texts and view ids that are on the screen into plain data for the detectors. */
internal class ScreenReader(private val service: GuardianAccessibilityService) {

    /** Instagram marks a Reel post in the home feed only by its view ids. */
    private fun isFeedReelViewId(resId: String?): Boolean {
        if (resId == null) return false
        if (resId.startsWith("com.instagram.android:id/clips_") && !resId.endsWith("clips_tab")) return true
        return ReelsRules.current.isFeedReelId(SocialAppCatalog.findByPackage(resId.substringBefore(':')), resId)
    }

    internal fun extractClickedNodeTexts(event: AccessibilityEvent): List<String> {
        val direct = extractEventTexts(event)
        if (direct.isNotEmpty()) return direct
        val source = runCatching { event.source }.getOrNull() ?: return emptyList()
        val viewIds = ArrayList<String>(4)
        val texts = ArrayList<String>(4)
        val classes = ArrayList<String>(4)
        val inputs = ArrayList<String>(4)
        collectTree(
            root = source,
            viewIds = viewIds,
            texts = texts,
            classes = classes,
            inputs = inputs,
            maxNodes = 14,
            maxDepth = 5,
            recycleRoot = true
        )
        return texts
    }

    internal fun extractEventTexts(event: AccessibilityEvent): List<String> {
        if (event.isPassword) return emptyList()
        val list = ArrayList<String>(4)
        event.text.forEach { cs ->
            val s = cs?.toString()?.trim()
            if (!s.isNullOrBlank()) list.add(s)
        }
        event.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let {
            list.add(it)
        }
        return list
    }

    internal fun extractPowerMenuOnlyContext(
        event: AccessibilityEvent?,
        expectedPkg: String
    ): ScreenUiContext {
        val viewIds = ArrayList<String>(24)
        val texts = ArrayList<String>(36)
        val classes = ArrayList<String>(16)
        val inputs = ArrayList<String>(8)

        event?.className?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let { classes.add(it) }
        event?.let(::extractEventTexts)?.forEach {
            texts.add(it)
            inputs.add(it)
        }

        val eventSource = runCatching { event?.source }.getOrNull()
        val sourcePkg = eventSource?.packageName?.toString().orEmpty()
        if (eventSource != null && (sourcePkg.isBlank() || AntiTamperDetector.isPowerMenuPackage(sourcePkg))) {
            collectTree(eventSource, viewIds, texts, classes, inputs, maxNodes = 64, maxDepth = 10, recycleRoot = true)
        } else if (eventSource != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            runCatching { eventSource.recycle() }
        }

        runCatching {
            val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            service.windows?.forEach { win ->
                val winRoot = win.root ?: return@forEach
                val winPkg = winRoot.packageName?.toString().orEmpty()
                if (winPkg == expectedPkg || AntiTamperDetector.isPowerMenuPackage(winPkg)) {
                    collectTree(winRoot, viewIds, texts, classes, inputs, maxNodes = 64, maxDepth = 10, recycleRoot = true)
                } else if (shouldRecycle) {
                    @Suppress("DEPRECATION")
                    runCatching { winRoot.recycle() }
                }
            }
        }
        return ScreenUiContext(viewIds, texts, classes, inputs)
    }

    internal fun extractWindowHierarchyUiContext(
        activeRoot: AccessibilityNodeInfo?,
        isTamperSurface: Boolean = false,
        includeAllWindows: Boolean = true,
        targetTamperPackage: String = ""
    ): ScreenUiContext {
        val viewIds = ArrayList<String>(36)
        val texts = ArrayList<String>(64)
        val classes = ArrayList<String>(24)
        val inputs = ArrayList<String>(12)
        val rootBudget = if (isTamperSurface) 420 else 110
        val depthLimit = if (isTamperSurface) 24 else MAX_INSPECTED_DEPTH
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val activeRootPkg = activeRoot?.packageName?.toString().orEmpty()
        val activeRootAllowed = !isTamperSurface ||
            targetTamperPackage.isBlank() ||
            activeRootPkg == targetTamperPackage
        if (activeRootAllowed) {
            collectTree(activeRoot, viewIds, texts, classes, inputs, maxNodes = rootBudget, maxDepth = depthLimit, recycleRoot = false)
        }
        var remainingBudget = if (isTamperSurface) 160 else 80
        if (includeAllWindows) {
            runCatching {
                service.windows?.forEach { win ->
                    val winRoot = win.root ?: return@forEach
                    val winPkg = winRoot.packageName?.toString().orEmpty()
                    val winAllowed = !isTamperSurface ||
                        targetTamperPackage.isBlank() ||
                        winPkg == targetTamperPackage
                    if (remainingBudget <= 0 || !winAllowed) {
                        if (shouldRecycle && winRoot !== activeRoot) {
                            @Suppress("DEPRECATION")
                            runCatching { winRoot.recycle() }
                        }
                        return@forEach
                    }
                    if (winRoot !== activeRoot) {
                        val before = texts.size + viewIds.size
                        val windowCap = if (isTamperSurface) 90 else 50
                        collectTree(winRoot, viewIds, texts, classes, inputs, maxNodes = remainingBudget.coerceAtMost(windowCap), maxDepth = depthLimit, recycleRoot = true)
                        val delta = ((texts.size + viewIds.size) - before).coerceAtLeast(1)
                        remainingBudget -= delta
                    } else if (shouldRecycle) {
                        @Suppress("DEPRECATION")
                        runCatching { winRoot.recycle() }
                    }
                }
            }
        }
        if (shouldRecycle && activeRoot != null) {
            @Suppress("DEPRECATION")
            runCatching { activeRoot.recycle() }
        }
        return ScreenUiContext(viewIds, texts, classes, inputs)
    }

    internal fun extractCombinedUiContext(
        event: AccessibilityEvent,
        includeAllWindows: Boolean,
        isBrowserContext: Boolean = false,
        isTamperSurface: Boolean = false,
        targetTamperPackage: String = ""
    ): ScreenUiContext {
        val viewIds = ArrayList<String>(36)
        val texts = ArrayList<String>(64)
        val classes = ArrayList<String>(24)
        val inputs = ArrayList<String>(12)

        event.className?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let {
            classes.add(it)
        }
        // In a browser only typed text is a query. A tapped link or a page announcement is not.
        val eventTextIsInput = !isBrowserContext || event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
        extractEventTexts(event).forEach {
            texts.add(it)
            if (eventTextIsInput) inputs.add(it)
        }

        val rootBudget = when {
            isBrowserContext -> 240
            isTamperSurface -> 420
            else -> 110
        }
        val depthLimit = if (isBrowserContext || isTamperSurface) 24 else MAX_INSPECTED_DEPTH
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val activeRoot = service.rootInActiveWindow
        val activeRootPkg = activeRoot?.packageName?.toString().orEmpty()
        val activeRootAllowed = !isTamperSurface ||
            targetTamperPackage.isBlank() ||
            activeRootPkg == targetTamperPackage
        if (activeRootAllowed) {
            collectTree(activeRoot, viewIds, texts, classes, inputs, maxNodes = rootBudget, maxDepth = depthLimit, recycleRoot = false)
        }
        val eventSource = runCatching { event.source }.getOrNull()
        if (eventSource != null) {
            if (eventSource !== activeRoot) {
                val sourcePkg = eventSource.packageName?.toString().orEmpty()
                val sourceAllowed = !isTamperSurface ||
                    targetTamperPackage.isBlank() ||
                    sourcePkg.isBlank() ||
                    sourcePkg == targetTamperPackage
                if (sourceAllowed) {
                    collectTree(eventSource, viewIds, texts, classes, inputs, maxNodes = 48, maxDepth = depthLimit, recycleRoot = true)
                } else if (shouldRecycle) {
                    @Suppress("DEPRECATION")
                    runCatching { eventSource.recycle() }
                }
            } else if (shouldRecycle) {
                @Suppress("DEPRECATION")
                runCatching { eventSource.recycle() }
            }
        }

        if (includeAllWindows) {
            var remainingBudget = when {
                isBrowserContext -> 120
                isTamperSurface -> 160
                else -> 80
            }
            val windowCap = if (isTamperSurface) 90 else 50
            runCatching {
                service.windows?.forEach { win ->
                    val winRoot = win.root ?: return@forEach
                    val winPkg = winRoot.packageName?.toString().orEmpty()
                    val winAllowed = !isTamperSurface ||
                        targetTamperPackage.isBlank() ||
                        winPkg == targetTamperPackage
                    if (remainingBudget <= 0 || !winAllowed) {
                        if (shouldRecycle && winRoot !== activeRoot) {
                            @Suppress("DEPRECATION")
                            runCatching { winRoot.recycle() }
                        }
                        return@forEach
                    }
                    if (winRoot !== activeRoot) {
                        val before = texts.size + viewIds.size
                        collectTree(winRoot, viewIds, texts, classes, inputs, maxNodes = remainingBudget.coerceAtMost(windowCap), maxDepth = depthLimit, recycleRoot = true)
                        val delta = ((texts.size + viewIds.size) - before).coerceAtLeast(1)
                        remainingBudget -= delta
                    } else if (shouldRecycle) {
                        @Suppress("DEPRECATION")
                        runCatching { winRoot.recycle() }
                    }
                }
            }
        }
        if (shouldRecycle && activeRoot != null) {
            @Suppress("DEPRECATION")
            runCatching { activeRoot.recycle() }
        }
        return ScreenUiContext(viewIds, texts, classes, inputs)
    }

    private fun extractUiContext(root: AccessibilityNodeInfo?): ScreenUiContext {
        if (root == null) return ScreenUiContext(emptyList(), emptyList(), emptyList())
        val viewIds = ArrayList<String>(32)
        val texts = ArrayList<String>(48)
        val classes = ArrayList<String>(24)
        val inputs = ArrayList<String>(8)
        collectTree(root, viewIds, texts, classes, inputs, recycleRoot = false)
        return ScreenUiContext(viewIds, texts, classes, inputs)
    }

    internal fun extractReelsUiContextForEvent(
        targetPkg: String,
        event: AccessibilityEvent,
        feedNodes: MutableList<FeedNode>? = null
    ): ScreenUiContext {
        val root = runCatching { service.rootInActiveWindow }.getOrNull()
        // The part of the screen an old event was about may show something else by now.
        val outdated = SystemClock.uptimeMillis() - event.eventTime > OUTDATED_SOURCE_MS
        val eventSource = if (outdated) null else runCatching { event.source }.getOrNull()
        val eventClassName = event.className?.toString()
        return try {
            extractReelsUiContext(
                targetPkg = targetPkg,
                root = root,
                eventSource = eventSource,
                eventClassName = eventClassName,
                feedNodes = feedNodes
            )
        } finally {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                if (root != null) {
                    @Suppress("DEPRECATION")
                    runCatching { root.recycle() }
                }
                if (eventSource != null && eventSource !== root) {
                    @Suppress("DEPRECATION")
                    runCatching { eventSource.recycle() }
                }
            }
        }
    }

    internal fun extractReelsUiContext(
        targetPkg: String,
        root: AccessibilityNodeInfo?,
        eventSource: AccessibilityNodeInfo? = null,
        eventClassName: String? = null,
        feedNodes: MutableList<FeedNode>? = null
    ): ScreenUiContext {
        val viewIds = ArrayList<String>(64)
        val texts = ArrayList<String>(96)
        val classes = ArrayList<String>(40)
        val inputs = ArrayList<String>(8)

        eventClassName?.trim()?.takeIf { it.isNotBlank() }?.let { classes.add(it) }

        val matchingWindowRoot = findTargetAppWindowRoot(targetPkg, root)
        val shouldInspectEventSource = eventSource != null &&
            eventSource != matchingWindowRoot &&
            eventSource != root &&
            runCatching { eventSource.isVisibleToUser }.getOrDefault(true)
        if (shouldInspectEventSource) {
            collectTree(
                root = eventSource,
                viewIds = viewIds,
                texts = texts,
                classes = classes,
                inputs = inputs,
                maxNodes = 220,
                maxDepth = 36,
                recycleRoot = false,
                skipInvisible = true,
                feedNodes = feedNodes
            )
        }

        if (matchingWindowRoot != null) {
            if (matchingWindowRoot.packageName?.toString() == FacebookLiteScreen.PACKAGE) {
                runCatching { facebookLiteViewIds(matchingWindowRoot) }.getOrNull()?.let(viewIds::addAll)
            }
            collectTree(
                root = matchingWindowRoot,
                viewIds = viewIds,
                texts = texts,
                classes = classes,
                inputs = inputs,
                maxNodes = 520,
                maxDepth = 40,
                recycleRoot = matchingWindowRoot !== root,
                skipInvisible = true,
                skipSubtree = if (shouldInspectEventSource) eventSource else null,
                feedNodes = feedNodes
            )
        }
        return ScreenUiContext(viewIds, texts, classes, inputs)
    }

    private fun facebookLiteViewIds(root: AccessibilityNodeInfo): List<String> {
        val screen = Rect()
        root.getBoundsInScreen(screen)
        var level = listOf(root)
        var visited = 0
        var mainList: ScreenBox? = null
        val ids = ArrayList<String>(2)
        // The lists lie about ten levels deep, below a handful of containers and the tab bar.
        repeat(16) {
            val deeper = ArrayList<AccessibilityNodeInfo>()
            for (node in level) {
                if (node.className?.toString()?.endsWith("RecyclerView") != true) {
                    deeper += childrenOf(node)
                    continue
                }
                val list = boxOf(node)
                val main = mainList
                if (main != null) {
                    if (FacebookLiteScreen.isListOnTop(main, list)) return ids + FacebookLiteScreen.COMMENTS_ID
                } else if (list.width >= screen.width() * 0.95f && list.height >= screen.height() / 2) {
                    mainList = list
                    val rows = childrenOf(node)
                    val boxes = ArrayList<ScreenBox>()
                    var inner = rows
                    repeat(3) {
                        inner = inner.flatMap(::childrenOf).take(80)
                        inner.mapTo(boxes, ::boxOf)
                    }
                    FacebookLiteScreen.viewIdFor(list, rows.map(::boxOf), boxes)?.let(ids::add)
                }
            }
            visited += level.size
            if (visited > 200 || deeper.isEmpty()) return ids
            level = deeper
        }
        return ids
    }

    private fun childrenOf(node: AccessibilityNodeInfo): List<AccessibilityNodeInfo> =
        (0 until node.childCount).mapNotNull { node.getChild(it) }.filter { it.isVisibleToUser }

    private fun boxOf(node: AccessibilityNodeInfo): ScreenBox {
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        return ScreenBox(bounds.left, bounds.top, bounds.right, bounds.bottom, node.isClickable)
    }

    internal fun findTargetAppWindowRoot(
        targetPkg: String,
        activeRoot: AccessibilityNodeInfo?
    ): AccessibilityNodeInfo? {
        val canonicalTarget = SocialAppCatalog.canonicalPackageFor(targetPkg)
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val activePkg = activeRoot?.packageName?.toString().orEmpty()
        val activeMatches = activeRoot != null &&
            (targetPkg.isBlank() || SocialAppCatalog.canonicalPackageFor(activePkg) == canonicalTarget)

        // With a single app on screen its root is already here. Asking for it again costs another
        // answer from an app that may be busy.
        if (activeMatches && activeRoot != null) {
            val appWindows = runCatching {
                service.windows?.count { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            }.getOrNull()
            if (appWindows == 1) return activeRoot
        }

        var bestWindowRoot: AccessibilityNodeInfo? = null
        var bestScore = Int.MIN_VALUE
        runCatching {
            service.windows?.forEach { win ->
                if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) return@forEach
                val winRoot = win.root ?: return@forEach
                val winPkg = winRoot.packageName?.toString().orEmpty()
                val matches = targetPkg.isBlank() || SocialAppCatalog.canonicalPackageFor(winPkg) == canonicalTarget
                if (!matches) {
                    if (shouldRecycle && winRoot !== activeRoot) {
                        @Suppress("DEPRECATION")
                        runCatching { winRoot.recycle() }
                    }
                    return@forEach
                }
                val isPip = service.mediaControl.isMiniFloatingPipWindow(win)
                val score = (if (!isPip) 8 else 0) +
                    (if (win.isFocused) 4 else 0) +
                    (if (win.isActive) 2 else 0)
                if (score > bestScore) {
                    if (bestWindowRoot != null && shouldRecycle && bestWindowRoot !== activeRoot) {
                        @Suppress("DEPRECATION")
                        runCatching { bestWindowRoot?.recycle() }
                    }
                    bestWindowRoot = winRoot
                    bestScore = score
                } else if (shouldRecycle && winRoot !== activeRoot) {
                    @Suppress("DEPRECATION")
                    runCatching { winRoot.recycle() }
                }
            }
        }
        if (bestWindowRoot != null) {
            return bestWindowRoot
        }
        return if (activeMatches) activeRoot else null
    }

    private fun collectTree(
        root: AccessibilityNodeInfo?,
        viewIds: MutableList<String>,
        texts: MutableList<String>,
        classes: MutableList<String>,
        inputs: MutableList<String>,
        maxNodes: Int = MAX_INSPECTED_NODES,
        maxDepth: Int = MAX_INSPECTED_DEPTH,
        recycleRoot: Boolean = false,
        skipInvisible: Boolean = false,
        skipSubtree: AccessibilityNodeInfo? = null,
        feedNodes: MutableList<FeedNode>? = null
    ) {
        if (root == null) return
        val bounds = Rect()
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)
        var visited = 0
        val shouldRecycle = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val rootPkg = runCatching { root.packageName?.toString() }.getOrNull()
        val isPlayStoreTree = rootPkg == "com.android.vending"
        var playToolbarCenterY = Int.MIN_VALUE
        var playToolbarHalfBand = 0
        val playBarCandidates = if (isPlayStoreTree) ArrayList<Pair<Int, String>>(6) else null

        while (queue.isNotEmpty() && visited < maxNodes) {
            val (node, depth) = queue.removeFirst()
            visited++
            val isRootNode = node === root

            if (skipSubtree != null && depth > 0 && node == skipSubtree) {
                if (shouldRecycle && (!isRootNode || recycleRoot)) {
                    @Suppress("DEPRECATION")
                    runCatching { node.recycle() }
                }
                continue
            }

            if (skipInvisible && depth > 0) {
                val visibleToUser = runCatching { node.isVisibleToUser }.getOrDefault(true)
                if (!visibleToUser) {
                    if (shouldRecycle && (!isRootNode || recycleRoot)) {
                        @Suppress("DEPRECATION")
                        runCatching { node.recycle() }
                    }
                    continue
                }
            }

            val isSensitiveField = runCatching { node.isPassword }.getOrDefault(false)
            val resId = node.viewIdResourceName?.takeIf { it.isNotBlank() }
            if (resId != null) viewIds.add(resId)
            val cls = node.className?.toString()?.takeIf { it.isNotBlank() }
            if (cls != null) classes.add(cls)

            if (!isSensitiveField) {
                val txt = node.text?.toString()?.takeIf { it.isNotBlank() }
                val desc = node.contentDescription?.toString()?.takeIf { it.isNotBlank() }
                if (txt != null) texts.add(txt)
                if (desc != null) texts.add(desc)
                val needBounds = feedNodes != null || (isPlayStoreTree && (txt != null || desc != null))
                if (needBounds) {
                    node.getBoundsInScreen(bounds)
                }
                if (feedNodes != null) {
                    // Unlabelled nodes are kept because the video itself usually has no text.
                    feedNodes.add(FeedNode((desc ?: txt).orEmpty(), bounds.left, bounds.top, bounds.right, bounds.bottom, node.isScrollable, isFeedReelViewId(resId)))
                    if (txt != null && desc != null && txt != desc) {
                        feedNodes.add(FeedNode(txt, bounds.left, bounds.top, bounds.right, bounds.bottom))
                    }
                }
                if (isPlayStoreTree && !bounds.isEmpty && bounds.top > 0) {
                    if (desc.equals("Navigate up", ignoreCase = true) ||
                        desc.equals("Search Google Play", ignoreCase = true) ||
                        desc.equals("Voice Search", ignoreCase = true)
                    ) {
                        playToolbarCenterY = bounds.centerY()
                        playToolbarHalfBand = maxOf(playToolbarHalfBand, bounds.height().coerceIn(48, 160))
                    } else if (txt != null && txt.length in 2..100 && bounds.height() <= 220) {
                        playBarCandidates?.add(bounds.centerY() to txt)
                    }
                }

                val idLower = resId?.lowercase().orEmpty()
                val clsLower = cls?.lowercase().orEmpty()
                val isDedicatedAddressOrSearchId = idLower.contains("url") ||
                    idLower.contains("omnibox") ||
                    idLower.contains("address") ||
                    idLower.contains("search") ||
                    idLower.contains("query") ||
                    idLower.contains("location_bar")
                val looksLikeRichWebEditor = !isDedicatedAddressOrSearchId &&
                    (idLower.contains("editor") || idLower.contains("compose") || idLower.contains("comment") ||
                        (txt?.length ?: 0) > 140 || clsLower == "android.view.view")
                val isUrlOrSearchNode = isDedicatedAddressOrSearchId ||
                    (!looksLikeRichWebEditor && (node.isEditable || clsLower.endsWith("edittext")))
                if (isUrlOrSearchNode && txt != null) {
                    inputs.add(txt)
                }
            }

            if (depth < maxDepth) {
                val count = node.childCount
                for (i in 0 until count) {
                    val child = node.getChild(i) ?: continue
                    queue.add(child to depth + 1)
                }
            }
            if (shouldRecycle && (!isRootNode || recycleRoot)) {
                @Suppress("DEPRECATION")
                runCatching { node.recycle() }
            }
        }
        if (playToolbarCenterY != Int.MIN_VALUE && playBarCandidates != null) {
            for ((centerY, candidate) in playBarCandidates) {
                if (kotlin.math.abs(centerY - playToolbarCenterY) <= playToolbarHalfBand && candidate !in inputs) {
                    inputs.add(candidate)
                }
            }
        }
        if (shouldRecycle) {
            while (queue.isNotEmpty()) {
                val (leftover, _) = queue.removeFirst()
                if (leftover !== root || recycleRoot) {
                    @Suppress("DEPRECATION")
                    runCatching { leftover.recycle() }
                }
            }
        }
    }
}
