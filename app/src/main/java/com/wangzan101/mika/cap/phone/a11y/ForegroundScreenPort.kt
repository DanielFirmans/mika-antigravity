package com.wangzan101.mika.cap.phone.a11y

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.wangzan101.mika.core.cap.phone.GesturePacing
import com.wangzan101.mika.core.device.access.AppAccessPolicy
import com.wangzan101.mika.core.screen.uistate.ActionResult
import com.wangzan101.mika.core.screen.uistate.DEFAULT_SWIPE_MS
import com.wangzan101.mika.core.screen.uistate.DOUBLE_TAP_GAP_MS
import com.wangzan101.mika.core.screen.uistate.Relocation
import com.wangzan101.mika.core.screen.uistate.ScreenPort
import com.wangzan101.mika.core.screen.uistate.ScreenSnapshot
import com.wangzan101.mika.core.screen.uistate.VisibleTextLine
import com.wangzan101.mika.core.screen.uistate.relocate
import com.wangzan101.mika.core.screen.visual.FrameGrid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import kotlin.math.min

/**
 * [ScreenPort] implementation that operates directly on the user's visible main screen
 * (`Display.DEFAULT_DISPLAY`) via [ScreenAccessibility] alone (no Shizuku / Wireless Debugging required).
 *
 * Floating Mika overlays are automatically concealed around main-display captures (`screenshotPng`,
 * `readVisibleText`, `frameGrid`) and bypassed during injected gestures via [ScreenAccessibility.dispatch].
 */
internal class ForegroundScreenPort(
    private val a11y: ScreenAccessibility,
    private val screenWidth: Int,
    private val screenHeight: Int,
    override val appAccess: AppAccessPolicy = AppAccessPolicy.ALLOW,
    private val pacing: GesturePacing = GesturePacing.human(),
) : ScreenPort {
    private val ids = NodeIds()
    @Volatile private var lastProtected = false

    private fun windows() = a11y.windowsOn(Display.DEFAULT_DISPLAY)

    private fun read() = ScreenReader.read(windows(), screenWidth, screenHeight)

    private fun treeHash() = ScreenReader.hash(windows())

    suspend fun accessPackages(): List<String?> = withContext(Dispatchers.IO) {
        windows().filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .map { it.root?.packageName?.toString() }
    }

    override suspend fun snapshot(): ScreenSnapshot = capture(register = true)

    override suspend fun peek(): ScreenSnapshot = capture(register = false)

    private suspend fun capture(register: Boolean): ScreenSnapshot = withContext(Dispatchers.IO) {
        val r = read()
        val after = treeHash()
        val snap = NodeSnapshot(snapshotId(), r.entries)
        if (register) ids.put(snap)
        ScreenSnapshot(
            snapshotId = snap.id,
            packageName = r.topPackage,
            elements = r.entries.map { it.element },
            width = screenWidth,
            height = screenHeight,
            changedDuringRead = after != r.hash,
            protected = lastProtected,
            hasWindow = r.anyAppWindow,
            windows = r.windows,
        )
    }

    private suspend fun captureMainBitmap(): ScreenAccessibility.MainShot {
        val conceal = withContext(Dispatchers.Main) {
            a11y.overlays().conceal().also { a11y.overlays().awaitFrames() }
        }
        return try {
            a11y.takeMainScreenshot()
        } finally {
            withContext(Dispatchers.Main + NonCancellable) { conceal.restore() }
        }
    }

    override suspend fun isProtected(): Boolean = lastProtected

    override suspend fun screenshotPng(): ByteArray? = withContext(Dispatchers.IO) {
        when (val shot = captureMainBitmap()) {
            is ScreenAccessibility.MainShot.Ok -> {
                lastProtected = false
                try {
                    ByteArrayOutputStream().use { out ->
                        shot.bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                        out.toByteArray()
                    }
                } finally {
                    shot.bitmap.recycle()
                }
            }
            ScreenAccessibility.MainShot.Secure -> {
                lastProtected = true
                null
            }
            is ScreenAccessibility.MainShot.Failed -> null
        }
    }

    override suspend fun readVisibleText(): List<VisibleTextLine>? = withContext(Dispatchers.IO) {
        when (val shot = captureMainBitmap()) {
            is ScreenAccessibility.MainShot.Ok -> {
                lastProtected = false
                // PhoneOcr.read handles bitmap recycling internally.
                runCatching { PhoneOcr.read(shot.bitmap) }.getOrNull()
            }
            ScreenAccessibility.MainShot.Secure -> {
                lastProtected = true
                null
            }
            is ScreenAccessibility.MainShot.Failed -> null
        }
    }

    override suspend fun frameGrid(): FrameGrid? = withContext(Dispatchers.IO) {
        when (val shot = captureMainBitmap()) {
            is ScreenAccessibility.MainShot.Ok -> {
                lastProtected = false
                try {
                    runCatching { FrameGrid.sample(shot.bitmap.width, shot.bitmap.height, shot.bitmap::getPixel) }.getOrNull()
                } finally {
                    shot.bitmap.recycle()
                }
            }
            ScreenAccessibility.MainShot.Secure -> {
                lastProtected = true
                null
            }
            is ScreenAccessibility.MainShot.Failed -> null
        }
    }

    private fun resolve(ref: String, snapshotId: String): Pair<AccessibilityNodeInfo, String?>? {
        val (entry, snapshot) = when (val l = ids.lookup(ref, snapshotId)) {
            is NodeIds.Lookup.Unknown -> return null
            is NodeIds.Lookup.Current -> {
                val n = l.entry.node
                val freshLocator = if (n.refresh()) ScreenReader.locatorOf(n, screenWidth, screenHeight) else null
                if (freshLocator == l.entry.locator.copy(context = null)) return n to null
                l.entry to l.snapshot
            }
            is NodeIds.Lookup.Old -> l.entry to l.snapshot
        }
        val now = read()
        return when (val r = relocate(entry.locator, snapshot.locators, now.entries.map { it.locator }, min(screenWidth, screenHeight))) {
            is Relocation.Found -> now.entries[r.index].let { it.node to it.element.name }
            else -> null
        }
    }

    private suspend fun verifiedAction(
        relocatedTo: String? = null,
        block: suspend () -> Boolean,
    ): ActionResult {
        val before = treeHash()
        val ok = block()
        if (!ok) return ActionResult.Failed("action_failed")
        waitStable(SETTLE_WAIT_MS)
        return ActionResult.Ok(changed = treeHash() != before, relocated = relocatedTo != null, relocatedTo = relocatedTo)
    }

    override suspend fun tapRef(ref: String, snapshotId: String): ActionResult = withContext(Dispatchers.IO) {
        val (node, relocatedTo) = resolve(ref, snapshotId) ?: return@withContext ActionResult.Failed("ref_expired")
        val target = node.selfAndAncestors(AndroidScreen.MAX_ANCESTORS).firstOrNull {
            it.isVisibleToUser && it.isClickable
        }
        val rect = Rect().also(node::getBoundsInScreen)
        verifiedAction(relocatedTo) {
            val clicked = target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            if (clicked) true
            else {
                val pt = pacing.within(rect.left, rect.top, rect.right, rect.bottom)
                a11y.taps(Display.DEFAULT_DISPLAY, pt.first.toFloat(), pt.second.toFloat(), 1, pacing.press(), 0L)
            }
        }
    }

    override suspend fun tapXY(x: Int, y: Int): ActionResult = withContext(Dispatchers.IO) {
        verifiedAction {
            delay(pacing.approach())
            val pt = pacing.near(x, y)
            a11y.taps(Display.DEFAULT_DISPLAY, pt.first.toFloat(), pt.second.toFloat(), 1, pacing.press(), 0L)
        }
    }

    override suspend fun doubleTapRef(ref: String, snapshotId: String): ActionResult = withContext(Dispatchers.IO) {
        val (node, relocatedTo) = resolve(ref, snapshotId) ?: return@withContext ActionResult.Failed("ref_expired")
        val rect = Rect().also(node::getBoundsInScreen)
        verifiedAction(relocatedTo) {
            val pt = pacing.within(rect.left, rect.top, rect.right, rect.bottom)
            a11y.taps(Display.DEFAULT_DISPLAY, pt.first.toFloat(), pt.second.toFloat(), 2, pacing.doublePress(), DOUBLE_TAP_GAP_MS)
        }
    }

    override suspend fun doubleTapXY(x: Int, y: Int): ActionResult = withContext(Dispatchers.IO) {
        verifiedAction {
            val pt = pacing.near(x, y)
            a11y.taps(Display.DEFAULT_DISPLAY, pt.first.toFloat(), pt.second.toFloat(), 2, pacing.doublePress(), DOUBLE_TAP_GAP_MS)
        }
    }

    override suspend fun longPressRef(ref: String, snapshotId: String, holdMs: Long): ActionResult = withContext(Dispatchers.IO) {
        val (node, relocatedTo) = resolve(ref, snapshotId) ?: return@withContext ActionResult.Failed("ref_expired")
        val target = node.selfAndAncestors(AndroidScreen.MAX_ANCESTORS).firstOrNull {
            it.isVisibleToUser && it.isLongClickable
        }
        val rect = Rect().also(node::getBoundsInScreen)
        verifiedAction(relocatedTo) {
            if (target?.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK) == true) true
            else {
                val pt = pacing.within(rect.left, rect.top, rect.right, rect.bottom)
                a11y.taps(Display.DEFAULT_DISPLAY, pt.first.toFloat(), pt.second.toFloat(), 1, holdMs.coerceAtLeast(500L), 0L)
            }
        }
    }

    override suspend fun longPressXY(x: Int, y: Int, holdMs: Long): ActionResult = withContext(Dispatchers.IO) {
        verifiedAction {
            val pt = pacing.near(x, y)
            a11y.taps(Display.DEFAULT_DISPLAY, pt.first.toFloat(), pt.second.toFloat(), 1, holdMs.coerceAtLeast(500L), 0L)
        }
    }

    private fun focusedEditable(): AccessibilityNodeInfo? {
        for (w in ScreenReader.contentWindows(windows())) {
            val root = w.root ?: continue
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && focused.isVisibleToUser && ScreenReader.canSetText(focused)) return focused
            val fallback = root.breadthFirst(AndroidScreen.MAX_DESCENDANTS).firstOrNull {
                it.isVisibleToUser && it.isFocused && ScreenReader.canSetText(it)
            }
            if (fallback != null) return fallback
        }
        return null
    }

    private suspend fun writeTextToNode(node: AccessibilityNodeInfo, text: String, relocatedTo: String?): ActionResult {
        if (!node.isFocused) {
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            if (!node.refresh() || !node.isFocused) {
                val rect = Rect().also(node::getBoundsInScreen)
                a11y.taps(Display.DEFAULT_DISPLAY, rect.centerX().toFloat(), rect.centerY().toFloat(), 1, pacing.press(), 0L)
                delay(150)
            }
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val before = treeHash()
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            delay(150)
            return ActionResult.Ok(changed = true, relocated = relocatedTo != null, relocatedTo = relocatedTo)
        }
        // Fallback to clipboard paste on main thread.
        val pasted = withContext(Dispatchers.Main) {
            runCatching {
                val cm = a11y.getSystemService(ClipboardManager::class.java)
                cm.setPrimaryClip(ClipData.newPlainText("", text))
            }.isSuccess && node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
        if (pasted) {
            delay(150)
            return ActionResult.Ok(changed = treeHash() != before || true, relocated = relocatedTo != null, relocatedTo = relocatedTo)
        }
        return ActionResult.Failed("type_failed")
    }

    override suspend fun typeText(ref: String?, snapshotId: String?, text: String): ActionResult = withContext(Dispatchers.IO) {
        var relocatedTo: String? = null
        val target = if (ref != null && snapshotId != null) {
            val (node, reloc) = resolve(ref, snapshotId) ?: return@withContext ActionResult.Failed("ref_expired")
            relocatedTo = reloc
            if (ScreenReader.canSetText(node)) node
            else node.breadthFirst(AndroidScreen.MAX_DESCENDANTS).firstOrNull { it.isVisibleToUser && ScreenReader.canSetText(it) }
                ?: run {
                    val rect = Rect().also(node::getBoundsInScreen)
                    a11y.taps(Display.DEFAULT_DISPLAY, rect.centerX().toFloat(), rect.centerY().toFloat(), 1, pacing.press(), 0L)
                    delay(250)
                    focusedEditable()
                }
        } else {
            focusedEditable()
        } ?: return@withContext ActionResult.Failed(AndroidScreen.NO_FOCUS)
        writeTextToNode(target, text, relocatedTo)
    }

    override suspend fun clearText(ref: String?, snapshotId: String?): ActionResult =
        typeText(ref, snapshotId, "")

    override suspend fun scroll(ref: String?, snapshotId: String?, down: Boolean): ActionResult = withContext(Dispatchers.IO) {
        var relocatedTo: String? = null
        val start = if (ref != null && snapshotId != null) {
            val resolved = resolve(ref, snapshotId) ?: return@withContext ActionResult.Failed("ref_expired")
            relocatedTo = resolved.second
            resolved.first
        } else {
            read().entries.firstOrNull { it.element.scrollable }?.node
        }
        val scrollable = start?.selfAndAncestors(AndroidScreen.MAX_ANCESTORS)?.firstOrNull { it.isScrollable }
        if (scrollable == null) {
            val cx = screenWidth / 2
            val (from, to) = if (down) screenHeight * 3 / 4 to screenHeight / 4 else screenHeight / 4 to screenHeight * 3 / 4
            val r = swipe(cx, from, cx, to, DEFAULT_SWIPE_MS)
            return@withContext if (r is ActionResult.Ok && relocatedTo != null) r.copy(relocated = true, relocatedTo = relocatedTo) else r
        }
        val action = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        verifiedAction(relocatedTo) { scrollable.performAction(action) }
    }

    override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long): ActionResult = withContext(Dispatchers.IO) {
        verifiedAction {
            delay(pacing.approach())
            val path = Path().apply {
                moveTo(x1.toFloat(), y1.toFloat())
                lineTo(x2.toFloat(), y2.toFloat())
            }
            a11y.gesture(Display.DEFAULT_DISPLAY, path, durationMs.coerceAtLeast(50L))
        }
    }

    override suspend fun gesture(paths: List<List<Pair<Int, Int>>>, durationMs: Long): ActionResult = withContext(Dispatchers.IO) {
        if (paths.isEmpty() || paths.size > 2 || paths.any { it.size < 2 || it.size > 32 }) {
            return@withContext ActionResult.Failed("invalid_gesture")
        }
        val androidPaths = paths.map { pts ->
            Path().apply {
                moveTo(pts.first().first.toFloat(), pts.first().second.toFloat())
                for (i in 1 until pts.size) {
                    lineTo(pts[i].first.toFloat(), pts[i].second.toFloat())
                }
            }
        }
        verifiedAction {
            delay(pacing.approach())
            a11y.gesture(Display.DEFAULT_DISPLAY, androidPaths, durationMs.coerceAtLeast(1L))
        }
    }

    override suspend fun back(): ActionResult = withContext(Dispatchers.IO) {
        verifiedAction { a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) }
    }

    override suspend fun pressKey(keyCode: Int): ActionResult = withContext(Dispatchers.IO) {
        when (keyCode) {
            KeyEvent.KEYCODE_BACK -> back()
            KeyEvent.KEYCODE_HOME -> verifiedAction { a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) }
            KeyEvent.KEYCODE_APP_SWITCH -> verifiedAction { a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS) }
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val node = focusedEditable()
                    if (node != null) {
                        verifiedAction {
                            node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                        }
                    } else {
                        ActionResult.Failed("key_unsupported_in_foreground_mode")
                    }
                } else {
                    ActionResult.Failed("key_unsupported_in_foreground_mode")
                }
            }
            else -> ActionResult.Failed("key_unsupported_in_foreground_mode")
        }
    }

    override suspend fun openApp(packageName: String, cold: Boolean): ActionResult = withContext(Dispatchers.IO) {
        val intent = a11y.packageManager.getLaunchIntentForPackage(packageName)
            ?: return@withContext ActionResult.Failed("app_not_installed")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (cold) intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val launched = runCatching { a11y.startActivity(intent) }.isSuccess
        if (!launched) return@withContext ActionResult.Failed("open_failed")
        awaitChange(LAUNCH_WAIT_MS)
        waitStable(SETTLE_WAIT_MS)
        ActionResult.Ok(changed = true)
    }

    override suspend fun openLink(action: String?, uri: String?, packageName: String?): ActionResult = withContext(Dispatchers.IO) {
        val parsedUri = uri?.let { runCatching { Uri.parse(it) }.getOrNull() }
        val intent = Intent(action ?: Intent.ACTION_VIEW, parsedUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (!packageName.isNullOrBlank()) setPackage(packageName)
        }
        val launched = runCatching { a11y.startActivity(intent) }.isSuccess
        if (!launched) return@withContext ActionResult.Failed("link_unresolved")
        awaitChange(LAUNCH_WAIT_MS)
        waitStable(SETTLE_WAIT_MS)
        ActionResult.Ok(changed = true)
    }

    override suspend fun shareText(packageName: String, text: String): ActionResult = withContext(Dispatchers.IO) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            setPackage(packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching { a11y.startActivity(intent) }.isSuccess
        if (!launched) return@withContext ActionResult.Failed("cannot_share")
        awaitChange(LAUNCH_WAIT_MS)
        waitStable(SETTLE_WAIT_MS)
        ActionResult.Ok(changed = true)
    }

    override suspend fun waitStable(timeoutMs: Long): Boolean = withContext(Dispatchers.IO) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs.coerceAtLeast(0L)
        var lastHash = treeHash()
        var quietSince = SystemClock.uptimeMillis()
        while (SystemClock.uptimeMillis() < deadline) {
            delay(80L)
            val nowHash = treeHash()
            val now = SystemClock.uptimeMillis()
            if (nowHash != lastHash) {
                lastHash = nowHash
                quietSince = now
            } else if (now - quietSince >= QUIET_WINDOW_MS) {
                return@withContext true
            }
        }
        false
    }

    override suspend fun awaitChange(timeoutMs: Long): Boolean = withContext(Dispatchers.IO) {
        withTimeoutOrNull(timeoutMs.coerceAtLeast(0L)) {
            a11y.eventsFor(Display.DEFAULT_DISPLAY).first { it.eventType and AndroidScreen.IGNORED_EVENTS == 0 }
        } != null
    }

    override fun uiChanges(): Flow<Unit> = flow {
        emitAll(a11y.eventsFor(Display.DEFAULT_DISPLAY).filter { it.eventType and AndroidScreen.IGNORED_EVENTS == 0 }.map { })
    }

    override suspend fun listApps(): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        launchableApps(a11y.packageManager, a11y.packageName)
    }

    private companion object {
        const val QUIET_WINDOW_MS = 350L
        const val SETTLE_WAIT_MS = 900L
        const val LAUNCH_WAIT_MS = 2_000L
    }
}
