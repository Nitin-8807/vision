package com.vision.ai.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.vision.ai.brain.VisionAgentEngine
import com.vision.ai.voice.VisionVoicePipeline
import kotlin.math.abs

/** Har app ke upar draggable Orb. Tap = suno. */
class FloatingOrb(private val context: Context, private val commands: QuickCommands) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private var view: View? = null

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (view != null || !Settings.canDrawOverlays(context)) return
        val size = (60 * context.resources.displayMetrics.density).toInt()
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            size, size, type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; y = size * 4 }
        val orb = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = size / 2f
                colors = intArrayOf(0xFFFFFFFF.toInt(), 0xFF00E5FF.toInt(), 0x552962FF)
            }
            contentDescription = "VISION orb"
        }
        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var moved = false
        orb.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; sx = lp.x; sy = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val mx = e.rawX - dx; val my = e.rawY - dy
                    if (abs(mx) > 12 || abs(my) > 12) moved = true
                    if (moved) { lp.x = sx + mx.toInt(); lp.y = sy + my.toInt(); wm.updateViewLayout(orb, lp) }
                }
                MotionEvent.ACTION_UP -> if (!moved) listen()
            }
            true
        }
        wm.addView(orb, lp)
        view = orb
    }

    private fun listen() = VisionVoicePipeline.startListening(context, onResult = { text ->
        if (!commands.handle(text)) VisionAgentEngine.submitGoal(context, text)
    })

    fun hide() {
        view?.let { wm.removeView(it) }
        view = null
    }
}
