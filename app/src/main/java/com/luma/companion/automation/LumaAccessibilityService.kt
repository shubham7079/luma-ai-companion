package com.luma.companion.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore
import android.graphics.Path
import android.os.Bundle
import android.os.Build
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

class LumaAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() { active = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) { }
    override fun onInterrupt() { }
    override fun onDestroy() { if (active === this) active = null; super.onDestroy() }

    fun run(command: LocalCommand, completed: (Boolean, String) -> Unit) {
        if (command.type == CommandType.UNKNOWN) { completed(false, "Try “scroll down”, “tap Search”, or “type …”."); return }
        val now = System.currentTimeMillis()
        if (now - lastActionAt < 500) { completed(false, "One moment — keeping a 500 ms safety pause."); return }
        if (++steps > 10) { steps = 0; completed(false, "Stopped at the 10 step safety limit."); return }
        steps = 0
        lastActionAt = now
        when (command.type) {
            CommandType.BACK -> completed(performGlobalAction(GLOBAL_ACTION_BACK), "Went back.")
            CommandType.HOME -> completed(performGlobalAction(GLOBAL_ACTION_HOME), "Went to the Home screen.")
            CommandType.RECENTS -> completed(performGlobalAction(GLOBAL_ACTION_RECENTS), "Opened recent apps.")
            CommandType.NOTIFICATIONS -> completed(performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS), "Opened notifications.")
            CommandType.QUICK_SETTINGS -> completed(performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS), "Opened Quick Settings.")
            CommandType.SCREENSHOT -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) completed(performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT), "Took a screenshot.")
                else completed(false, "Screenshot command requires Android 9 or newer.")
            }
            CommandType.SCROLL_DOWN, CommandType.SCROLL_UP -> {
                val node = findScrollable(targetRoot())
                val action = if (command.type == CommandType.SCROLL_DOWN) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                completed(node?.performAction(action) == true, if (node == null) "I couldn't find a scrollable area." else "Scrolled.")
            }
            CommandType.TAP_TEXT -> {
                val node = findText(targetRoot(), command.argument)
                completed(clickable(node), if (node == null) "I couldn't find “${command.argument}”." else "Tapped ${command.argument}.")
            }
            CommandType.LONG_PRESS_TEXT -> {
                val node = findText(targetRoot(), command.argument)
                completed(longClick(node), if (node == null) "I couldn't find “${command.argument}”." else "Pressed ${command.argument}.")
            }
            CommandType.SWIPE_LEFT, CommandType.SWIPE_RIGHT, CommandType.SWIPE_UP, CommandType.SWIPE_DOWN -> swipe(command.type, completed)
            CommandType.CALL, CommandType.SEND_MESSAGE -> {
                val action = if (command.type == CommandType.CALL) ContactActionActivity.ACTION_CALL else ContactActionActivity.ACTION_MESSAGE
                val intent = Intent(this, ContactActionActivity::class.java)
                    .putExtra(ContactActionActivity.EXTRA_ACTION, action)
                    .putExtra(ContactActionActivity.EXTRA_RECIPIENT, command.argument)
                    .putExtra(ContactActionActivity.EXTRA_BODY, command.detail)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { startActivity(intent); completed(true, if (command.type == CommandType.CALL) "Opening the contact picker or dialer. Review the number and tap Call." else "Opening a message draft. Review it and tap Send when ready.") }
                    .onFailure { completed(false, "I couldn't open the phone or message app.") }
            }
            CommandType.TAKE_PHOTO -> {
                val camera = Intent(MediaStore.ACTION_IMAGE_CAPTURE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val opened = runCatching { startActivity(camera); true }.getOrDefault(false)
                completed(opened, if (opened) "Camera opened. Tap its shutter to take the photo." else "No camera app is available.")
            }
            CommandType.DELETE_SELECTED -> {
                val deleteControl = findText(targetRoot(), "delete") ?: findText(targetRoot(), "move to trash") ?: findText(targetRoot(), "trash")
                val deletedRequest = clickable(deleteControl)
                completed(deletedRequest, if (deletedRequest) "Tapped the visible delete control. Review and confirm in the app if it asks again." else "Select the file or photo first. I couldn't find a visible Delete or Trash control.")
            }
            CommandType.TYPE_TEXT -> {
                val node = findEditable(targetRoot())
                if (node?.isPassword == true) { completed(false, "For safety, Luma won’t enter text into password fields."); return }
                val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, command.argument) }
                completed(node?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) == true, if (node == null) "I couldn't find a text field." else "Entered text.")
            }
            CommandType.OPEN_APP -> {
                val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val apps = packageManager.queryIntentActivities(launcher, 0)
                val exact = apps.filter { it.loadLabel(packageManager).toString().equals(command.argument, ignoreCase = true) }
                val close = apps.filter { app ->
                    val label = app.loadLabel(packageManager).toString().lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), "").trim()
                    val asked = command.argument.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), "").trim()
                    label.split(Regex("\\s+")).any { word -> editDistance(word, asked) <= if (asked.length < 5) 1 else 2 }
                }
                val match = exact.firstOrNull() ?: close.singleOrNull()
                val launch = match?.let { Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(it.activityInfo.packageName, it.activityInfo.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                val opened = launch?.let { runCatching { startActivity(it); true }.getOrDefault(false) } ?: false
                completed(opened, if (opened) "Opened ${command.argument}." else "I couldn't find an app called “${command.argument}”.")
            }
            else -> completed(false, "I couldn't do that yet.")
        }
    }

    /** Prefer the app behind Luma's small overlay instead of the overlay's own window. */
    private fun targetRoot(): AccessibilityNodeInfo? =
        windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.root?.packageName?.toString() != packageName }?.root
            ?: rootInActiveWindow

    private fun findScrollable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) findScrollable(node.getChild(i))?.let { return it }
        return null
    }
    private fun findText(node: AccessibilityNodeInfo?, target: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val label = (node.text?.toString() ?: node.contentDescription?.toString()).orEmpty()
        val targetWords = target.lowercase().split(Regex("\\s+")).filter(String::isNotBlank)
        val labelWords = label.lowercase().split(Regex("[^\\p{L}\\p{N}]+" )).filter(String::isNotBlank)
        val exactMatch = label.contains(target, ignoreCase = true)
        val closeMatch = targetWords.isNotEmpty() && targetWords.all { requested ->
            labelWords.any { visible -> visible.contains(requested) || requested.contains(visible) || editDistance(visible, requested) <= if (requested.length < 5) 1 else 2 }
        }
        if (exactMatch || closeMatch) return node
        for (i in 0 until node.childCount) findText(node.getChild(i), target)?.let { return it }
        return null
    }
    private fun clickable(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        if (node.isClickable) return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        return clickable(node.parent)
    }
    private fun longClick(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        if (node.isLongClickable && node.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return true
        return longClick(node.parent)
    }

    private fun swipe(type: CommandType, completed: (Boolean, String) -> Unit) {
        val metrics = resources.displayMetrics
        val w = metrics.widthPixels.toFloat()
        val h = metrics.heightPixels.toFloat()
        val path = Path()
        val (sx, sy, ex, ey) = when (type) {
            CommandType.SWIPE_LEFT -> listOf(w * .82f, h * .5f, w * .18f, h * .5f)
            CommandType.SWIPE_RIGHT -> listOf(w * .18f, h * .5f, w * .82f, h * .5f)
            CommandType.SWIPE_UP -> listOf(w * .5f, h * .82f, w * .5f, h * .18f)
            else -> listOf(w * .5f, h * .18f, w * .5f, h * .82f)
        }
        path.moveTo(sx, sy); path.lineTo(ex, ey)
        val gesture = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 350)).build()
        val queued = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) = completed(true, "Swiped ${type.name.removePrefix("SWIPE_").lowercase()}.")
            override fun onCancelled(gestureDescription: GestureDescription?) = completed(false, "The swipe was cancelled by Android.")
        }, null)
        if (!queued) completed(false, "Android couldn't start that swipe.")
    }
    private fun findEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable) return node
        for (i in 0 until node.childCount) findEditable(node.getChild(i))?.let { return it }
        return null
    }

    private fun editDistance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            for (j in b.indices) current[j + 1] = minOf(current[j] + 1, previous[j + 1] + 1, previous[j] + if (a[i] == b[j]) 0 else 1)
            previous = current
        }
        return previous[b.length]
    }
    companion object {
        @Volatile var active: LumaAccessibilityService? = null
        private var lastActionAt = 0L
        private var steps = 0
        fun dispatch(command: LocalCommand, completed: (Boolean, String) -> Unit) =
            active?.run(command, completed) ?: completed(false, "Turn on Luma’s Accessibility access in Settings to run actions.")
    }
}
