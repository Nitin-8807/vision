package com.vision.ai.ui
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.*
import android.view.animation.LinearInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.vision.ai.brain.VisionAgentEngine
import com.vision.ai.core.AgentState
import com.vision.ai.core.VisionStateHub
import com.vision.ai.voice.VisionVoicePipeline
import kotlin.math.abs

/** ULTRON Floating Liquid Orb + Double-tap/Hold Mini Glass Chat Box merged into VISION. */
object VisionFloatingOrb {
    private val handler = Handler(Looper.getMainLooper())
    private var wm: WindowManager? = null
    private var orbView: OrbView? = null
    private var chatPanel: LinearLayout? = null
    private var appCtx: Context? = null
    private var lastTapMs = 0L
    private val singleTap = Runnable {
        val ctx = appCtx ?: return@Runnable
        VisionVoicePipeline.startListening(ctx, onResult = { VisionAgentEngine.submitGoal(ctx, it) })
    }
    private fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun show(ctx: Context) {
        val c = ctx.applicationContext; appCtx = c; wm = c.getSystemService(WindowManager::class.java)
        VisionHoloCursor.init(c)
        if (orbView != null || !Settings.canDrawOverlays(c)) return
        val sz = dp(c, 58)
        val lp = WindowManager.LayoutParams(
            sz, sz, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = c.resources.displayMetrics.widthPixels - sz - dp(c, 10); y = c.resources.displayMetrics.heightPixels / 3 }
        val v = OrbView(c).apply {
            var sx = 0; var sy = 0; var tx = 0f; var ty = 0f; var dm = 0L; var drag = false
            setOnTouchListener { _, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> { sx = lp.x; sy = lp.y; tx = ev.rawX; ty = ev.rawY; dm = System.currentTimeMillis(); drag = false; true }
                    MotionEvent.ACTION_MOVE -> { val dx = (ev.rawX - tx).toInt(); val dy = (ev.rawY - ty).toInt(); if (abs(dx) > 12 || abs(dy) > 12) drag = true; lp.x = sx + dx; lp.y = sy + dy; try { wm?.updateViewLayout(this, lp) } catch (_: Exception) {}; true }
                    MotionEvent.ACTION_UP -> {
                        if (!drag) {
                            val now = System.currentTimeMillis()
                            if (now - dm >= 520L || now - lastTapMs < 290L) { handler.removeCallbacks(singleTap); lastTapMs = 0L; toggleChat(c) }
                            else { lastTapMs = now; handler.postDelayed(singleTap, 290L) }
                        }; true
                    }
                    else -> false
                }
            }
        }
        try { wm?.addView(v, lp); orbView = v } catch (_: Exception) { orbView = null }
    }

    fun toggleChat(ctx: Context) { if (chatPanel != null) hideChat() else showChat(ctx) }
    private fun showChat(ctx: Context) {
        if (chatPanel != null || !Settings.canDrawOverlays(ctx)) return
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 14))
            background = GradientDrawable().apply { setColor(Color.parseColor("#E8050B16")); cornerRadius = dp(ctx, 20).toFloat(); setStroke(dp(ctx, 1), Color.parseColor("#9900E5FF")) }
        }
        val hdr = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        hdr.addView(TextView(ctx).apply { text = "VISION × ULTRON"; setTextColor(Color.parseColor("#00E5FF")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); typeface = Typeface.MONOSPACE; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })
        hdr.addView(TextView(ctx).apply { text = " EYE "; setTextColor(Color.parseColor("#38BDF8")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); setOnClickListener { hideChat(); VisionAgentEngine.submitGoal(ctx, "Look at current screen and explain concisely.") } })
        hdr.addView(TextView(ctx).apply { text = " CAM "; setTextColor(Color.parseColor("#BB86FC")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); setOnClickListener { hideChat(); ctx.startActivity(Intent(ctx, CameraCaptureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } })
        hdr.addView(TextView(ctx).apply { text = " STOP "; setTextColor(Color.parseColor("#FF5252")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); setOnClickListener { VisionAgentEngine.cancel(ctx); hideChat() } })
        hdr.addView(TextView(ctx).apply { text = "  ✕"; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setOnClickListener { hideChat() } })
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(ctx, 10), 0, 0) }
        val inp = EditText(ctx).apply { hint = "Command VISION..."; setHintTextColor(Color.parseColor("#94A3B8")); setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f); setSingleLine(true); imeOptions = EditorInfo.IME_ACTION_SEND; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        val go = Button(ctx).apply { text = "GO"; setTextColor(Color.BLACK); background = GradientDrawable().apply { setColor(Color.parseColor("#00E5FF")); cornerRadius = dp(ctx, 12).toFloat() }; setOnClickListener { inp.text.toString().trim().takeIf { it.isNotEmpty() }?.let { hideChat(); VisionAgentEngine.submitGoal(ctx, it) } } }
        inp.setOnEditorActionListener { _, _, _ -> inp.text.toString().trim().takeIf { it.isNotEmpty() }?.let { hideChat(); VisionAgentEngine.submitGoal(ctx, it) }; true }
        row.addView(inp); row.addView(go); panel.addView(hdr); panel.addView(row)
        val lp = WindowManager.LayoutParams((ctx.resources.displayMetrics.widthPixels * 0.90f).toInt(), WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = dp(ctx, 84); softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE }
        try { wm?.addView(panel, lp); chatPanel = panel; inp.requestFocus(); handler.postDelayed({ try { ctx.getSystemService(InputMethodManager::class.java)?.showSoftInput(inp, InputMethodManager.SHOW_IMPLICIT) } catch (_: Exception) {} }, 120) } catch (_: Exception) { chatPanel = null }
    }
    fun hideChat() { val c = appCtx; chatPanel?.let { p -> try { c?.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(p.windowToken, 0) } catch (_: Exception) {}; try { wm?.removeView(p) } catch (_: Exception) {} }; chatPanel = null }
    fun hide() { handler.removeCallbacks(singleTap); hideChat(); VisionHoloCursor.hide(); orbView?.let { it.stopAnim(); try { wm?.removeView(it) } catch (_: Exception) {} }; orbView = null }

    private class OrbView(ctx: Context) : View(ctx) {
        private var pulse = 0.85f; private var angle = 0f
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val glass = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(120, 255, 255, 255); style = Paint.Style.STROKE; strokeWidth = 2.5f }
        private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4.5f; strokeCap = Paint.Cap.ROUND }
        private val anim = ValueAnimator.ofFloat(0f, 1f).apply { duration = 2600; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator(); addUpdateListener { val f = it.animatedValue as Float; angle = f * 360f; pulse = 0.84f + 0.14f * kotlin.math.sin(f * Math.PI * 2).toFloat(); invalidate() }; start() }
        fun stopAnim() { anim.cancel() }
        override fun onDraw(c: Canvas) {
            val st = VisionStateHub.agentState.value
            val c1 = when (st) { AgentState.LISTENING -> Color.parseColor("#00E676"); AgentState.THINKING -> Color.parseColor("#BB86FC"); AgentState.ACTING -> Color.parseColor("#FFC107"); AgentState.SPEAKING -> Color.parseColor("#00E5FF"); AgentState.ERROR -> Color.parseColor("#FF1744"); else -> Color.parseColor("#00E5FF") }
            val c2 = Color.parseColor("#FF1744")
            val cx = width / 2f; val cy = height / 2f; val r = (width.coerceAtMost(height) / 2f) - 2f
            fill.shader = RadialGradient(cx, cy, r * pulse, intArrayOf(Color.argb(215, Color.red(c1), Color.green(c1), Color.blue(c1)), Color.argb(80, Color.red(c2), Color.green(c2), Color.blue(c2)), Color.TRANSPARENT), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r * pulse, fill)
            val ar = RectF(cx - r * 0.62f, cy - r * 0.62f, cx + r * 0.62f, cy + r * 0.62f)
            arc.color = c1; c.drawArc(ar, angle, 110f, false, arc); arc.color = c2; c.drawArc(ar, angle + 180f, 95f, false, arc)
            c.drawCircle(cx, cy, r * 0.44f, glass)
        }
    }
}