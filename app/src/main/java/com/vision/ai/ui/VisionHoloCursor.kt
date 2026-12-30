package com.vision.ai.ui
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator

/** ULTRON Holographic Skydive Cursor merged into VISION (touch pass-through, never blocks taps). */
object VisionHoloCursor {
    private val h = Handler(Looper.getMainLooper())
    private var wm: WindowManager? = null
    private var view: HoloCursorView? = null
    private var appCtx: Context? = null
    private var curX = 540f; private var curY = 1200f
    private val hideRun = Runnable { removeNow() }

    fun init(ctx: Context) { appCtx = ctx.applicationContext; wm = appCtx?.getSystemService(WindowManager::class.java) }

    fun moveAndPulse(x: Int, y: Int, label: String? = null) {
        h.post {
            val ctx = appCtx ?: return@post
            if (!Settings.canDrawOverlays(ctx)) return@post
            if (view == null) {
                val p = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
                )
                val v = HoloCursorView(ctx)
                try { wm?.addView(v, p); view = v } catch (_: Exception) { return@post }
            }
            val v = view ?: return@post
            val sx = curX; val sy = curY; val tx = x.toFloat(); val ty = y.toFloat()
            curX = tx; curY = ty
            v.setActionLabel(label)
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 260L; interpolator = DecelerateInterpolator()
                addUpdateListener { a -> val f = a.animatedValue as Float; v.updatePos(sx + (tx - sx) * f, sy + (ty - sy) * f) }
                start()
            }
            v.triggerShockwave()
            h.removeCallbacks(hideRun); h.postDelayed(hideRun, 1650L)
        }
    }

    fun hide() { h.post { removeNow() } }
    private fun removeNow() { view?.let { try { wm?.removeView(it) } catch (_: Exception) {} }; view = null }

    private class HoloCursorView(ctx: Context) : View(ctx) {
        private var px = 540f; private var py = 1200f
        private val trail = ArrayList<PointF>(); private var ripple = 0f; private var label: String? = null
        private val d = ctx.resources.displayMetrics.density
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        private val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#00E5FF"); style = Paint.Style.STROKE; strokeWidth = 2f * d }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.4f * d }
        private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(220, 5, 10, 22); style = Paint.Style.FILL }
        private val txtP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#00E5FF"); textSize = 10.5f * d; typeface = Typeface.MONOSPACE; isFakeBoldText = true }
        private val path = Path()

        fun setActionLabel(l: String?) { label = l?.take(14)?.uppercase(); invalidate() }
        fun updatePos(nx: Float, ny: Float) { trail.add(0, PointF(px, py)); while (trail.size > 6) trail.removeAt(trail.lastIndex); px = nx; py = ny; invalidate() }
        fun triggerShockwave() { ValueAnimator.ofFloat(0f, 1f).apply { duration = 450L; interpolator = DecelerateInterpolator(); addUpdateListener { ripple = it.animatedValue as Float; invalidate() }; start() } }

        override fun onDraw(c: Canvas) {
            for (i in trail.indices) {
                val pt = trail[i]; glow.shader = null
                glow.color = Color.argb(((1f - i / 6f) * 140).toInt(), 0, 229, 255)
                c.drawCircle(pt.x, pt.y, ((7f - i * 0.9f) * d * 0.7f).coerceAtLeast(2f), glow)
            }
            glow.shader = RadialGradient(px, py, 24f * d, intArrayOf(Color.argb(120, 0, 229, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            c.drawCircle(px, py, 24f * d, glow)
            if (ripple > 0.01f && ripple < 0.99f) {
                ring.color = Color.argb(((1f - ripple) * 240).toInt(), 0, 229, 255); c.drawCircle(px, py, ripple * 36f * d, ring)
                val r2 = (ripple - 0.18f).coerceAtLeast(0f)
                if (r2 > 0f) { ring.color = Color.argb(((1f - r2) * 190).toInt(), 255, 23, 68); c.drawCircle(px, py, r2 * 26f * d, ring) }
            }
            ring.color = Color.argb(190, 0, 229, 255); ring.strokeWidth = 1.6f * d; c.drawCircle(px, py, 10f * d, ring)
            val s = d * 0.95f
            path.reset(); path.moveTo(px, py); path.lineTo(px, py + 24f * s); path.lineTo(px + 6.5f * s, py + 18f * s)
            path.lineTo(px + 13f * s, py + 25f * s); path.lineTo(px + 16.5f * s, py + 21.5f * s); path.lineTo(px + 10f * s, py + 14.5f * s); path.lineTo(px + 18f * s, py + 13.5f * s); path.close()
            c.drawPath(path, arrow); c.drawPath(path, rim)
            label?.takeIf { it.isNotBlank() }?.let { txt ->
                val tw = txtP.measureText(txt); val bx = px + 18f * d; val by = py - 8f * d
                val r = RectF(bx, by - 14f * d, bx + tw + 14f * d, by + 6f * d)
                c.drawRoundRect(r, 10f * d, 10f * d, pill)
                ring.color = Color.argb(180, 0, 229, 255); ring.strokeWidth = 1f * d; c.drawRoundRect(r, 10f * d, 10f * d, ring)
                c.drawText(txt, bx + 7f * d, by - 0.5f * d, txtP)
            }
        }
    }
}