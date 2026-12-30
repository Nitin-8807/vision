package com.vision.ai.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

data class UiElement(
    val index: Int,
    val className: String,
    val text: String,
    val contentDesc: String,
    val resourceId: String,
    val bounds: Rect,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val isPassword: Boolean
) {
    val label: String
        get() = when {
            isPassword -> "[PASSWORD_FIELD]"
            text.isNotBlank() -> text
            contentDesc.isNotBlank() -> contentDesc
            resourceId.isNotBlank() -> resourceId.substringAfterLast('/')
            else -> className.substringAfterLast('.')
        }
}

/**
 * OpenGUI-style Accessibility Service with XML tree grounding, bounding boxes,
 * node/coordinate click, long-click, text input, swipe/scroll, global actions,
 * Android 11+ screenshot capture, and banking/password safety guards.
 */
class VisionAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: VisionAccessibilityService? = null

        private val SENSITIVE_PACKAGES = setOf(
            "com.google.android.apps.nbu.paisa.user", // Google Pay
            "com.phonepe.app",
            "net.one97.paytm",
            "in.org.npci.upiapp", // BHIM
            "com.dreamplug.androidapp", // CRED
            "com.snapwork.hdfc",
            "com.sbi.lotusintouch",
            "com.csam.icici.bank.imobile",
            "com.axis.mobile",
            "com.x8bit.bitwarden",
            "com.onepassword.android",
            "keepass2android.keepass2android"
        )
    }

    @Volatile
    private var lastElements: List<UiElement> = emptyList()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }

    fun currentPackageName(): String = rootInActiveWindow?.packageName?.toString() ?: ""

    fun isSensitiveAppOpen(): Boolean {
        val pkg = currentPackageName().lowercase()
        return SENSITIVE_PACKAGES.any { pkg == it } ||
            pkg.contains("bank") || pkg.contains("wallet") ||
            pkg.contains("pay") || pkg.contains("authenticator")
    }

    /**
     * Extracts compact XML-style UI hierarchy with bounding boxes & interaction flags.
     */
    fun dumpUiXml(maxNodes: Int = 85): String {
        val root = rootInActiveWindow ?: return "<screen error=\"no_active_window\" />"
        val pkg = root.packageName?.toString() ?: "unknown"
        if (isSensitiveAppOpen()) {
            lastElements = emptyList()
            return "<screen package=\"$pkg\" protected=\"true\" note=\"Sensitive banking/payment/password app blocked for safety\" />"
        }

        val collected = mutableListOf<UiElement>()
        val sb = StringBuilder()
        sb.append("<screen package=\"").append(escapeXml(pkg)).append("\">\n")
        traverseNode(root, collected, sb, maxNodes)
        sb.append("</screen>")
        lastElements = collected
        return sb.toString()
    }

    private fun traverseNode(
        node: AccessibilityNodeInfo?,
        out: MutableList<UiElement>,
        sb: StringBuilder,
        maxNodes: Int
    ) {
        if (node == null || out.size >= maxNodes) return
        val rect = Rect()
        node.getBoundsInScreen(rect)
        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val resId = node.viewIdResourceName.orEmpty()
        val cls = node.className?.toString().orEmpty()
        val clickable = node.isClickable
        val editable = node.isEditable
        val scrollable = node.isScrollable
        val isPassword = node.isPassword

        val interesting = clickable || editable || scrollable || text.isNotEmpty() || desc.isNotEmpty()
        if (interesting && rect.width() > 0 && rect.height() > 0) {
            val idx = out.size
            val el = UiElement(
                index = idx,
                className = cls,
                text = if (isPassword) "[REDACTED]" else text.take(80),
                contentDesc = desc.take(60),
                resourceId = resId,
                bounds = rect,
                clickable = clickable,
                editable = editable,
                scrollable = scrollable,
                isPassword = isPassword
            )
            out.add(el)
            sb.append("  <node id=\"").append(idx)
                .append("\" cls=\"").append(cls.substringAfterLast('.'))
                .append("\" bounds=\"[").append(rect.left).append(",").append(rect.top)
                .append("][").append(rect.right).append(",").append(rect.bottom).append("]\"")
            if (el.text.isNotEmpty()) sb.append(" text=\"").append(escapeXml(el.text)).append("\"")
            if (el.contentDesc.isNotEmpty()) sb.append(" desc=\"").append(escapeXml(el.contentDesc)).append("\"")
            if (clickable) sb.append(" clickable=\"true\"")
            if (editable) sb.append(" editable=\"true\"")
            if (scrollable) sb.append(" scrollable=\"true\"")
            if (isPassword) sb.append(" password=\"true\"")
            sb.append(" />\n")
        }

        for (i in 0 until node.childCount) {
            if (out.size >= maxNodes) break
            traverseNode(node.getChild(i), out, sb, maxNodes)
        }
    }

    fun getElementByIndex(index: Int): UiElement? = lastElements.firstOrNull { it.index == index }

    fun clickByIndex(index: Int): Boolean {
        val el = getElementByIndex(index) ?: return false
        return performTap(el.bounds.exactCenterX(), el.bounds.exactCenterY())
    }

    fun longClickByIndex(index: Int): Boolean {
        val el = getElementByIndex(index) ?: return false
        return performLongPress(el.bounds.exactCenterX(), el.bounds.exactCenterY())
    }

    fun clickByText(query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return false
        val root = rootInActiveWindow ?: return false
        val matches = root.findAccessibilityNodeInfosByText(q)
        for (node in matches) {
            if (clickNodeOrParent(node)) return true
        }
        val el = lastElements.firstOrNull {
            it.text.contains(q, ignoreCase = true) || it.contentDesc.contains(q, ignoreCase = true)
        }
        return if (el != null) performTap(el.bounds.exactCenterX(), el.bounds.exactCenterY()) else false
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo?): Boolean {
        var cur = node
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur.isClickable) {
                return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            cur = cur.parent
            depth++
        }
        return false
    }

    fun performTap(x: Float, y: Float): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        if (com.vision.ai.core.VisionPrefs.isHoloCursorEnabled(this)) com.vision.ai.ui.VisionHoloCursor.moveAndPulse(x.toInt(), y.toInt(), "TAP")
        val path = Path().apply { moveTo(x.coerceAtLeast(1f), y.coerceAtLeast(1f)) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 90))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun performLongPress(x: Float, y: Float, durationMs: Long = 750L): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        if (com.vision.ai.core.VisionPrefs.isHoloCursorEnabled(this)) com.vision.ai.ui.VisionHoloCursor.moveAndPulse(x.toInt(), y.toInt(), "TAP")
        val path = Path().apply { moveTo(x.coerceAtLeast(1f), y.coerceAtLeast(1f)) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun performSwipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 380L): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        if (com.vision.ai.core.VisionPrefs.isHoloCursorEnabled(this)) com.vision.ai.ui.VisionHoloCursor.moveAndPulse(x2.toInt(), y2.toInt(), "SWIPE")
        val path = Path().apply {
            moveTo(x1.coerceAtLeast(1f), y1.coerceAtLeast(1f))
            lineTo(x2.coerceAtLeast(1f), y2.coerceAtLeast(1f))
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun scroll(direction: String): Boolean {
        val dm = resources.displayMetrics
        val cx = dm.widthPixels / 2f
        val h = dm.heightPixels.toFloat()
        return when (direction.lowercase()) {
            "up" -> performSwipe(cx, h * 0.30f, cx, h * 0.78f)
            "left" -> performSwipe(dm.widthPixels * 0.2f, h * 0.5f, dm.widthPixels * 0.85f, h * 0.5f)
            "right" -> performSwipe(dm.widthPixels * 0.85f, h * 0.5f, dm.widthPixels * 0.2f, h * 0.5f)
            else -> performSwipe(cx, h * 0.78f, cx, h * 0.30f)
        }
    }

    fun typeText(text: String, targetNodeIndex: Int? = null): Boolean {
        if (isSensitiveAppOpen()) return false
        val root = rootInActiveWindow ?: return false
        var target: AccessibilityNodeInfo? = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (target == null && targetNodeIndex != null) {
            val el = getElementByIndex(targetNodeIndex)
            if (el != null) {
                performTap(el.bounds.exactCenterX(), el.bounds.exactCenterY())
                target = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            }
        }
        if (target == null) {
            target = findFirstEditable(root)
        }
        if (target == null || target.isPassword) return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable && !node.isPassword) return node
        for (i in 0 until node.childCount) {
            val found = findFirstEditable(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    fun pressBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun pressHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun pressRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun openNotifications(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)

    suspend fun captureScreenshotBase64(): String? = suspendCancellableCoroutine { cont ->
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || isSensitiveAppOpen()) {
            cont.resume(null)
            return@suspendCancellableCoroutine
        }
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        try {
                            val hb = screenshot.hardwareBuffer
                            val raw = Bitmap.wrapHardwareBuffer(hb, screenshot.colorSpace)
                                ?.copy(Bitmap.Config.ARGB_8888, false)
                            hb.close()
                            if (raw != null) {
                                val targetW = 720
                                val targetH = ((raw.height * targetW.toFloat()) / raw.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
                                val scaled = Bitmap.createScaledBitmap(raw, targetW, targetH, true)
                                val out = ByteArrayOutputStream()
                                scaled.compress(Bitmap.CompressFormat.JPEG, 68, out)
                                cont.resume(Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
                                raw.recycle()
                                scaled.recycle()
                            } else {
                                cont.resume(null)
                            }
                        } catch (_: Exception) {
                            cont.resume(null)
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        cont.resume(null)
                    }
                }
            )
        } catch (_: Exception) {
            cont.resume(null)
        }
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("\"", "&quot;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
