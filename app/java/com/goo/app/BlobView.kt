package com.goo.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

class BlobView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    interface Listener {
        fun onBlobTap()
        fun onBlobDrag(dx: Float, dy: Float, rawX: Float, rawY: Float)
        fun onBlobDragEnd()
    }

    var listener: Listener? = null
    var rampColor: Int = Prefs.RAMP_DEFAULT
    var eyesColor: Int = Prefs.EYES_DEFAULT
    var eyeStyle: String = "round"
    var grain: Float = 0.35f
    var stretchFactor: Float = 0.6f
    var give: Float = 0.5f
    var squintOn: Boolean = true
    var followsTaps: Boolean = true
    var previewMode: Boolean = false
    private var drawCx = -1f
    private var drawCy = -1f
    private var clipL = Float.NaN
    private var clipT = Float.NaN
    private var clipR = Float.NaN
    private var clipB = Float.NaN
        set(value) {
            field = value
            invalidate()
        }

    // Resting edge for eye direction: left, right, top, bottom
    var edge: String = "right"
        set(value) {
            field = value
            invalidate()
        }

    private var dragging = false
    private var moving = false
    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var dragTotalX = 0f
    private var dragTotalY = 0f
    private var stretchAmt = 0f
    private var stretchAngle = 0f
    private var blinkT = 0f
    private var sleeping = false
    private var lookX = 0f
    private var lookY = 0f
    private var scale = 1f
    private var squintAmt = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val speckPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hiPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    init {
        isClickable = true
    }

    fun applyPrefs(p: android.content.SharedPreferences) {
        rampColor = Prefs.ramp(p)
        eyesColor = Prefs.eyes(p)
        eyeStyle = Prefs.eyeStyle(p)
        grain = Prefs.grain(p) / 100f
        stretchFactor = 0.25f + Prefs.stretch(p) / 100f * 1.35f
        give = Prefs.give(p) / 100f
        squintOn = Prefs.squint(p)
        followsTaps = Prefs.follow(p)
        invalidate()
    }

    /** Places the blob center at (x, y) inside this view, so a window kept on screen can draw the blob half tucked into a screen edge. */
    fun setDrawCenter(x: Float, y: Float) {
        drawCx = x
        drawCy = y
        invalidate()
    }

    /** Clips drawing to the usable screen area (below the status bar, above the navigation bar). */
    fun setClipRect(l: Float, t: Float, r: Float, b: Float) {
        clipL = l; clipT = t; clipR = r; clipB = b
        invalidate()
    }

    fun isSleeping() = sleeping

    fun setSleeping(b: Boolean) {
        if (sleeping == b) return
        sleeping = b
        if (!b) {
            scale = 0.94f
            ValueAnimator.ofFloat(0.94f, 1.06f, 1f).apply {
                duration = 320
                interpolator = DecelerateInterpolator()
                addUpdateListener { scale = it.animatedValue as Float; invalidate() }
                start()
            }
            blinkOnce()
        }
        invalidate()
    }

    fun wake() {
        if (sleeping) setSleeping(false)
    }

    fun blinkOnce() {
        if (previewMode || listener == null) {
            if (blinkT > 0f) return
        }
        ValueAnimator.ofFloat(0f, 1f, 0f).apply {
            duration = 190
            addUpdateListener { blinkT = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    fun lookAtPoint(px: Float, py: Float) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cx0 = if (drawCx >= 0f) drawCx else w / 2f
        val cy0 = if (drawCy >= 0f) drawCy else h / 2f
        val dx = px - cx0
        val dy = py - cy0
        val len = hypot(dx, dy)
        if (len < 1f) { lookX = 0f; lookY = 0f } else {
            val k = min(1f, len / (min(w, h) * 0.9f))
            lookX = dx / len * k
            lookY = dy / len * k
        }
        invalidate()
    }

    fun clearLook() {
        lookX = 0f; lookY = 0f
        invalidate()
    }

    /** Called by the service each frame while dragged. Values are pixels from the drag start. */
    fun setDrag(totalDx: Float, totalDy: Float) {
        dragTotalX = totalDx
        dragTotalY = totalDy
        moving = true
        val len = hypot(totalDx, totalDy)
        val r = min(width, height) * 0.5f
        if (r > 0f) {
            stretchAmt = min(1f, len / (r * 1.9f))
            if (len > 2f) stretchAngle = Math.toDegrees(atan2(totalDy.toDouble(), totalDx.toDouble())).toFloat()
        }
        if (squintOn) squintAmt = stretchAmt else 0f
        invalidate()
    }

    fun setResting(springBounce: Boolean = true) {
        moving = false
        dragTotalX = 0f; dragTotalY = 0f
        squintAmt = 0f
        lookX = 0f; lookY = 0f
        val startStretch = stretchAmt
        val startScale = scale
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = (420 - give * 180).toLong().coerceAtLeast(200)
        anim.interpolator = if (springBounce) OvershootInterpolator(0.35f + give * 0.55f) else DecelerateInterpolator()
        anim.addUpdateListener {
            val t = it.animatedValue as Float
            stretchAmt = startStretch * (1f - t).coerceAtLeast(0f)
            val target = if (springBounce) (1f + 0.16f * (1f - t) * sin(t * Math.PI).toFloat() * give) else 1f
            scale = startScale + (target - startScale) * t
            invalidate()
        }
        anim.start()
    }

    private fun springTap() {
        ValueAnimator.ofFloat(1f, 1.18f, 0.94f, 1f).apply {
            duration = 330
            interpolator = DecelerateInterpolator()
            addUpdateListener { scale = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX; downRawY = event.rawY
                lastRawX = event.rawX; lastRawY = event.rawY
                dragTotalX = 0f; dragTotalY = 0f
                dragging = false; moving = false
                wake()
                if (previewMode) {
                    if (followsTaps) lookAtPoint(event.x, event.y)
                    springTap()
                    blinkOnce()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val rawX = event.rawX; val rawY = event.rawY
                val dx = rawX - lastRawX
                val dy = rawY - lastRawY
                lastRawX = rawX; lastRawY = rawY
                if (!dragging) {
                    if (hypot(rawX - downRawX, rawY - downRawY) > slop) {
                        dragging = true
                        if (!previewMode) {
                            listener?.onBlobDrag(dx, dy, rawX, rawY)
                            return true
                        }
                    }
                }
                if (previewMode) {
                    if (followsTaps) lookAtPoint(event.x, event.y)
                } else if (dragging) {
                    listener?.onBlobDrag(dx, dy, rawX, rawY)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    dragging = false
                    if (!previewMode) listener?.onBlobDragEnd()
                } else if (!previewMode && event.actionMasked == MotionEvent.ACTION_UP) {
                    listener?.onBlobTap()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val saveCount = canvas.save()
        if (!clipL.isNaN()) canvas.clipRect(clipL, clipT, clipR, clipB)
        val cx = if (drawCx >= 0f) drawCx else w / 2f
        val cy = if (drawCy >= 0f) drawCy else h / 2f
        val baseR = min(w, h) * 0.5f * 0.86f
        val r = baseR * scale

        // inward direction (away from the edge) for the eyes at rest
        var inX = 0f; var inY = 0f
        when (edge) {
            "left" -> { inX = 1f }
            "right" -> { inX = -1f }
            "top" -> { inY = 1f }
            "bottom" -> { inY = -1f }
        }
        // during a drag the blob is free, so eyes go toward the center / finger
        val dragBlend = if (moving) 1f else 0f
        val dirX = inX * (1f - dragBlend)
        val dirY = inY * (1f - dragBlend)
        val eyeBaseX = cx + dirX * r * 0.32f + lookX * r * 0.15f
        val eyeBaseY = cy + dirY * r * 0.30f + lookY * r * 0.15f
        val sepX: Float; val sepY: Float
        if (dirX == 0f && dirY == 0f) { sepX = 1f; sepY = 0f } else { sepX = -dirY; sepY = dirX }
        val sep = r * 0.22f
        val e1x = eyeBaseX + sepX * sep
        val e1y = eyeBaseY + sepY * sep
        val e2x = eyeBaseX - sepX * sep
        val e2y = eyeBaseY - sepY * sep

        var body = rampColor
        if (sleeping) body = Prefs.darken(Prefs.lighten(body, 0.05f), 0.18f)

        val rx = r * (1f + 0.42f * stretchAmt * stretchFactor)
        val ry = r * (1f - 0.16f * stretchAmt * stretchFactor)

        canvas.save()
        canvas.translate(cx, cy)
        if (stretchAmt > 0.001f) canvas.rotate(stretchAngle)
        rect.set(-rx, -ry, rx, ry)

        bodyPaint.shader = RadialGradient(
            -rx * 0.35f, -ry * 0.4f, maxOf(rx, ry) * 1.65f,
            intArrayOf(Prefs.lighten(body, 0.32f), body, Prefs.darken(body, 0.16f)),
            floatArrayOf(0f, 0.58f, 1f), Shader.TileMode.CLAMP
        )
        bodyPaint.color = body
        path.reset()
        // soft organic blob outline (slightly squarish rounded oval)
        path.addRoundRect(rect, rx * 0.96f, ry * 0.96f, Path.Direction.CW)
        canvas.drawPath(path, bodyPaint)

        // grain speckles
        if (grain > 0.01f) {
            canvas.save()
            canvas.clipPath(path)
            speckPaint.color = Color.WHITE
            val count = 110
            var seed = 7919L
            for (i in 0 until count) {
                seed = (seed * 1103515245L + 12345L) and 0x7FFFFFFFL
                val u = ((seed shr 8) % 1000) / 1000f
                seed = (seed * 1103515245L + 12345L) and 0x7FFFFFFFL
                val v = ((seed shr 8) % 1000) / 1000f
                val px = (u - 0.5f) * 2f * rx * 0.92f
                val py = (v - 0.5f) * 2f * ry * 0.92f
                speckPaint.alpha = (grain * 60f * (0.4f + 0.6f * u)).toInt().coerceIn(0, 255)
                speckPaint.color = if (i % 3 == 0) Color.rgb(20, 16, 40) else Color.WHITE
                canvas.drawCircle(px, py, r * 0.022f, speckPaint)
            }
            canvas.restore()
        }

        // glossy highlight
        hiPaint.color = Color.WHITE
        hiPaint.alpha = 46
        rect.set(-rx * 0.62f, -ry * 0.78f, -rx * 0.06f, -ry * 0.46f)
        canvas.drawOval(rect, hiPaint)
        hiPaint.alpha = 26
        rect.set(rx * 0.28f, -ry * 0.74f, rx * 0.46f, -ry * 0.62f)
        canvas.drawOval(rect, hiPaint)

        canvas.restore()

        // eyes are drawn in screen orientation (no rotation)
        eyePaint.color = eyesColor
        eyePaint.style = Paint.Style.FILL
        val ew: Float; val eh: Float
        when (eyeStyle) {
            "soft" -> { ew = r * 0.30f; eh = r * 0.34f }
            "wide" -> { ew = r * 0.32f; eh = r * 0.46f }
            else -> { ew = r * 0.26f; eh = r * 0.38f }
        }
        if (sleeping) {
            eyePaint.style = Paint.Style.STROKE
            eyePaint.strokeWidth = r * 0.075f
            eyePaint.strokeCap = Paint.Cap.ROUND
            val cw = r * 0.30f
            for (p in arrayOf(floatArrayOf(e1x, e1y), floatArrayOf(e2x, e2y))) {
                path.reset()
                path.moveTo(p[0] - cw / 2f, p[1])
                path.quadTo(p[0], p[1] + r * 0.15f, p[0] + cw / 2f, p[1])
                canvas.drawPath(path, eyePaint)
            }
            eyePaint.style = Paint.Style.FILL
        } else {
            var hScale = 1f - 0.9f * blinkT
            if (squintOn) hScale *= (1f - 0.6f * squintAmt)
            val hh = eh * hScale
            for (p in arrayOf(floatArrayOf(e1x, e1y), floatArrayOf(e2x, e2y))) {
                rect.set(p[0] - ew / 2f, p[1] - hh / 2f, p[0] + ew / 2f, p[1] + hh / 2f)
                canvas.drawRoundRect(rect, ew / 2f, ew / 2f, eyePaint)
            }
        }
        canvas.restoreToCount(saveCount)
    }
}
