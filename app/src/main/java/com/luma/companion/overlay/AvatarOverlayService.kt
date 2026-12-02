package com.luma.companion.overlay

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.luma.companion.automation.CommandType
import com.luma.companion.automation.GlobalVoiceService
import com.luma.companion.automation.IntentParser
import com.luma.companion.automation.LocalCommand
import com.luma.companion.automation.LumaAccessibilityService
import kotlin.math.abs

class AvatarOverlayService : Service() {
    private lateinit var wm: WindowManager
    private var root: LinearLayout? = null
    private var message: TextView? = null
    private var confirm: Button? = null
    private var cancel: Button? = null
    private var commandInput: EditText? = null
    private var pending: LocalCommand? = null
    private var expanded = false
    private var avatar: AvatarView? = null
    private var header: LinearLayout? = null
    private var actions: LinearLayout? = null
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) root?.visibility = View.GONE
            if (intent?.action == Intent.ACTION_SCREEN_ON) root?.visibility = View.VISIBLE
        }
    }

    override fun onCreate() {
        super.onCreate()
        active = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val filter = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON) }
        registerReceiver(screenReceiver, filter, Context.RECEIVER_EXPORTED)
        buildOverlay()
    }

    private fun buildOverlay() {
        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(9), dp(12), dp(12))
            background = rounded(0xF7FFFFFF.toInt(), 0xFFE8E4EE.toInt(), 20)
            elevation = dp(8).toFloat()
        }
        header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        message = TextView(this).apply { text = "Kuku is ready"; textSize = 12f; setTextColor(0xFF28263B.toInt()); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        header!!.addView(message, LinearLayout.LayoutParams(0, dp(34), 1f))
        header!!.addView(Button(this).apply { text = "−"; textSize = 18f; minWidth = 0; setPadding(0, 0, 0, 0); setOnClickListener { setExpanded(false) } }, LinearLayout.LayoutParams(dp(38), dp(34)))
        shell.addView(header, LinearLayout.LayoutParams(-1, -2))
        avatar = AvatarView(this).apply { onTap = { setExpanded(!expanded) } }
        shell.addView(avatar, LinearLayout.LayoutParams(dp(54), dp(54)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        commandInput = EditText(this).apply {
            hint = "Type a command"
            textSize = 14f
            setSingleLine(true)
            setPadding(dp(10), 0, dp(10), 0)
            background = rounded(0xFFF8F6F2.toInt(), 0xFFE7E2EB.toInt(), 14)
        }
        shell.addView(commandInput, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(5) })
        actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(6), 0, 0) }
        val listen = Button(this).apply { text = "Mic"; textSize = 12f; setTextColor(-1); background = rounded(0xFF6758D8.toInt(), null, 15); setOnClickListener {
            if (GlobalVoiceService.active == null) updateStatus("Open Luma and enable cross-app voice first.") else GlobalVoiceService.requestListen(this@AvatarOverlayService)
        } }
        val run = Button(this).apply { text = "Run"; textSize = 12f; setOnClickListener { runTypedCommand() } }
        actions!!.addView(listen, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(5) })
        actions!!.addView(run, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginStart = dp(5) })
        shell.addView(actions, LinearLayout.LayoutParams(-1, -2))
        val safety = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; visibility = View.GONE }
        confirm = Button(this).apply { text = "Confirm"; textSize = 12f; setOnClickListener {
            val command = pending
            pending = null
            safety.visibility = View.GONE
            if (command != null) GlobalVoiceService.active?.runCommand(command) ?: LumaAccessibilityService.dispatch(command) { ok, result -> updateStatus(if (ok) result else "Not done: $result") }
        } }
        cancel = Button(this).apply { text = "Cancel"; textSize = 12f; setOnClickListener { pending = null; safety.visibility = View.GONE; updateStatus("Cancelled. No action taken.") } }
        safety.addView(confirm, LinearLayout.LayoutParams(0, dp(42), 1f)); safety.addView(cancel, LinearLayout.LayoutParams(0, dp(42), 1f))
        shell.addView(safety, LinearLayout.LayoutParams(-1, -2))
        root = shell
        val params = WindowManager.LayoutParams(dp(210), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            android.graphics.PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = dp(14); y = dp(130) }
        wm.addView(shell, params)
        setExpanded(false)
    }

    private fun setExpanded(value: Boolean) {
        expanded = value
        header?.visibility = if (value) View.VISIBLE else View.GONE
        commandInput?.visibility = if (value) View.VISIBLE else View.GONE
        actions?.visibility = if (value) View.VISIBLE else View.GONE
        root?.let { shell ->
            (shell.getChildAt(shell.childCount - 1) as? LinearLayout)?.visibility = if (value && pending != null) View.VISIBLE else View.GONE
            val params = shell.layoutParams as? WindowManager.LayoutParams
            if (params != null) { params.width = dp(if (value) 220 else 80); wm.updateViewLayout(shell, params) }
        }
    }

    private fun runTypedCommand() {
        val raw = commandInput?.text?.toString()?.trim().orEmpty()
        if (raw.isBlank()) { updateStatus("Type a short command first."); return }
        val command = IntentParser.parse(raw)
        if (command.type == CommandType.UNKNOWN) { updateStatus("Try scroll down, tap Search, type hello, go back, or open Settings."); return }
        if (IntentParser.requiresConfirmation(raw)) { showConfirmation(command); return }
        GlobalVoiceService.active?.runCommand(command) ?: LumaAccessibilityService.dispatch(command) { ok, result -> updateStatus(if (ok) result else "Not done: $result") }
    }

    private fun showConfirmation(command: LocalCommand) {
        pending = command
        message?.text = "Please review: ${command.original}"
        setExpanded(true)
        root?.let { shell -> (shell.getChildAt(shell.childCount - 1) as? LinearLayout)?.visibility = View.VISIBLE }
    }

    private fun updateStatus(text: String) { message?.text = text }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopSelf()
            ACTION_SHOW -> updateStatus(intent.getStringExtra(EXTRA_MESSAGE).orEmpty())
        }
        return START_STICKY
    }
    override fun onDestroy() {
        runCatching { unregisterReceiver(screenReceiver) }
        root?.let { runCatching { wm.removeView(it) } }
        root = null
        active = null
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, stroke: Int?, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat(); if (stroke != null) setStroke(dp(1), stroke)
    }

    private class AvatarView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        var onTap: (() -> Unit)? = null
        private var downX = 0f; private var downY = 0f; private var originX = 0; private var originY = 0
        private val wm = context.getSystemService(WINDOW_SERVICE) as WindowManager
        override fun onDraw(canvas: android.graphics.Canvas) {
            super.onDraw(canvas)
            val bounce = (kotlin.math.sin(System.currentTimeMillis() / 280.0) * 3).toFloat()
            postInvalidateDelayed(34)
            val unit = minOf(width, height).toFloat() / 100f
            val cx = width / 2f; val cy = height * .47f + bounce * unit
            paint.color = 0xFF6558D8.toInt(); canvas.drawCircle(cx, cy, 43f * unit, paint)
            paint.color = 0xFFFFDCCB.toInt(); canvas.drawCircle(cx, cy-3f*unit, 32f*unit, paint)
            paint.color = 0xFF40395B.toInt(); canvas.drawCircle(cx-11f*unit, cy-5f*unit, 3f*unit, paint); canvas.drawCircle(cx+11f*unit, cy-5f*unit, 3f*unit, paint)
            paint.color = 0xFFFFA3A1.toInt(); canvas.drawCircle(cx-20f*unit, cy+7f*unit, 4f*unit, paint); canvas.drawCircle(cx+20f*unit, cy+7f*unit, 4f*unit, paint)
        }
        override fun onTouchEvent(event: MotionEvent): Boolean {
            val outer = parent as? View ?: return false
            val window = outer.layoutParams as? WindowManager.LayoutParams ?: return false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { downX=event.rawX; downY=event.rawY; originX=window.x; originY=window.y; return true }
                MotionEvent.ACTION_MOVE -> { window.x=originX+(event.rawX-downX).toInt(); window.y=originY+(event.rawY-downY).toInt(); wm.updateViewLayout(outer,window); return true }
                MotionEvent.ACTION_UP -> { val slop = 8 * resources.displayMetrics.density; if (abs(event.rawX-downX) < slop && abs(event.rawY-downY) < slop) onTap?.invoke(); return true }
            }
            return true
        }
    }

    companion object {
        const val ACTION_STOP = "com.luma.companion.action.STOP_OVERLAY"
        private const val ACTION_SHOW = "com.luma.companion.action.SHOW_OVERLAY_STATUS"
        private const val EXTRA_MESSAGE = "message"
        @Volatile var active: AvatarOverlayService? = null
        fun showStatus(context: Context, text: String) { active?.updateStatus(text) ?: context.startService(Intent(context, AvatarOverlayService::class.java).setAction(ACTION_SHOW).putExtra(EXTRA_MESSAGE, text)) }
        fun showConfirmation(context: Context, command: LocalCommand) {
            val service = active
            if (service == null) { context.startActivity(Intent(context, com.luma.companion.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return }
            service.showConfirmation(command)
        }
    }
}
