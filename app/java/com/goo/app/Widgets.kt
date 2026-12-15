package com.goo.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import kotlin.math.min

class ToggleView(c: Context) : View(c) {
    var checked = false
        private set
    private var t = 0f
    private var onToggle: ((Boolean) -> Unit)? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        isClickable = true
        isFocusable = true
    }

    fun setOn(start: Boolean, animate: Boolean, toggle: ((Boolean) -> Unit)? = null) {
        val changed = checked != start
        checked = start
        onToggle = toggle
        if (!animate) {
            t = if (start) 1f else 0f
            invalidate()
        } else if (changed) {
            ValueAnimator.ofFloat(t, if (start) 1f else 0f).apply {
                duration = 180
                interpolator = DecelerateInterpolator()
                addUpdateListener { t = it.animatedValue as Float; invalidate() }
                start()
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val d = resources.displayMetrics.density
        setMeasuredDimension((50 * d).toInt(), (30 * d).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cy = h / 2f
        val r = h / 2f
        val offCol = 0xFF363642.toInt(); val onCol = 0xFFFF5C93.toInt()
        val col = blend(offCol, onCol, t)
        paint.color = col
        canvas.drawRoundRect(0f, 0f, w, h, r, r, paint)
        val kr = r - 3.5f * resources.displayMetrics.density
        val kx = kr + 3.5f * resources.displayMetrics.density + (w - 2 * kr - 7f * resources.displayMetrics.density) * t
        knob.color = 0x33FFFFFF
        canvas.drawCircle(kx, cy + resources.displayMetrics.density, kr + 1f, knob)
        knob.color = Color.WHITE
        canvas.drawCircle(kx, cy, kr, knob)
    }

    private fun blend(a: Int, b: Int, f: Float): Int {
        val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * f).toInt()
        val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * f).toInt()
        val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f).toInt()
        return Color.rgb(r, g, bl)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val nx = !checked
            performClick()
            checked = nx
            onToggle?.invoke(nx)
            t = if (nx) 1f else 0f
            invalidate()
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}

class SwatchRow(c: Context, private val presets: IntArray, private val isRing: Boolean, private val onPick: (Int, Boolean) -> Unit) : LinearLayout(c) {
    private val swatches = mutableListOf<SwatchView>()
    init {
        orientation = HORIZONTAL
        val d = resources.displayMetrics.density
        for ((i, col) in presets.withIndex()) {
            val s = SwatchView(c, col, false)
            s.contentDescription = labelFor(i)
            s.setOnClickListener { onPick(col, false) }
            addView(s, LayoutParams((38 * d).toInt(), (38 * d).toInt()).apply { rightMargin = (4 * d).toInt() })
            swatches.add(s)
        }
        val custom = SwatchView(c, 0, true)
        custom.contentDescription = if (isRing) "Custom eyes colour" else "Custom ramp colour"
        custom.setOnClickListener { onPick(0, true) }
        addView(custom, LayoutParams((38 * d).toInt(), (38 * d).toInt()))
        swatches.add(custom)
    }
    private fun labelFor(i: Int): String = (if (isRing) "Eyes " else "Ramp ") + listOf("one", "two", "three").getOrElse(i) { "$i" }
    fun update(current: Int) {
        val idx = presets.indexOf(current)
        for ((i, s) in swatches.withIndex()) {
            s.isSel = if (i < presets.size) idx == i else idx < 0
            s.invalidate()
        }
    }
}

class SwatchView(c: Context, private val color: Int, private val isCustom: Boolean) : View(c) {
    var isSel = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG)
    init {
        isClickable = true
    }
    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val r = min(width, height) / 2f - 3f * resources.displayMetrics.density
        if (isCustom) {
            ring.style = Paint.Style.STROKE
            ring.strokeWidth = 6f * resources.displayMetrics.density
            ring.shader = SweepGradient(cx, cy, intArrayOf(
                0xFFFF4D4D.toInt(), 0xFFFFD24D.toInt(), 0xFF6BE36B.toInt(), 0xFF4DD8E6.toInt(),
                0xFF5B7BFF.toInt(), 0xFFC65BFF.toInt(), 0xFFFF4D9E.toInt(), 0xFFFF4D4D.toInt()
            ), null)
            canvas.drawCircle(cx, cy, r - 6f * resources.displayMetrics.density, ring)
            p.style = Paint.Style.FILL
            p.color = 0xFF2A2A33.toInt()
            canvas.drawCircle(cx, cy, r - 13f * resources.displayMetrics.density, p)
            p.color = 0xFF0E0E11.toInt()
            canvas.drawCircle(cx, cy, r - 16f * resources.displayMetrics.density, p)
            ring.shader = null
        } else {
            p.style = Paint.Style.FILL
            p.color = color
            canvas.drawCircle(cx, cy, r, p)
            // subtle white inner rim so dark swatches stay visible on the card
            ring.style = Paint.Style.STROKE
            ring.strokeWidth = 1.5f * resources.displayMetrics.density
            ring.color = 0x33FFFFFF
            canvas.drawCircle(cx, cy, r, ring)
        }
        if (isSel) {
            ring.style = Paint.Style.STROKE
            ring.strokeWidth = 3f * resources.displayMetrics.density
            ring.color = 0xFFFF5C93.toInt()
            canvas.drawCircle(cx, cy, r + 1.5f * resources.displayMetrics.density, ring)
        }
    }
}

class EdgePicView(c: Context) : View(c) {
    var mode = "auto"
    var isSel = false
    var rampColor = Prefs.RAMP_DEFAULT
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    init {
        isClickable = true
    }
    fun setState(m: String, sel: Boolean, color: Int) {
        mode = m; isSel = sel; rampColor = color
        invalidate()
    }
    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val w = width.toFloat(); val h = height.toFloat()
        p.style = Paint.Style.FILL
        p.color = if (isSel) 0xFF2B1B25.toInt() else 0xFF23232B.toInt()
        canvas.drawRoundRect(0f, 0f, w, h, 18f * d, 18f * d, p)
        if (isSel) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2f * d
            p.color = 0xFFFF5C93.toInt()
            canvas.drawRoundRect(1f * d, 1f * d, w - 1f * d, h - 1f * d, 17f * d, 17f * d, p)
            p.style = Paint.Style.FILL
        }
        // little phone
        val pw = w * 0.42f
        val ph = h * 0.60f
        val left = (w - pw) / 2f
        val top = h * 0.10f
        p.color = 0xFF3A3A48.toInt()
        canvas.drawRoundRect(left, top, left + pw, top + ph, 9f * d, 9f * d, p)
        p.color = 0xFF17171E.toInt()
        canvas.drawRoundRect(left + 2.5f * d, top + 2.5f * d, left + pw - 2.5f * d, top + ph - 2.5f * d, 7f * d, 7f * d, p)
        // blob tab
        p.color = rampColor
        val br = 7f * d
        if (mode == "left" || mode == "auto") {
            val cy = top + ph / 2f
            canvas.drawCircle(left, cy, br, p)
        }
        if (mode == "right" || mode == "auto") {
            val cy = top + ph / 2f
            canvas.drawCircle(left + pw, cy, br, p)
        }
        // label
        text.color = if (isSel) 0xFFFF5C93.toInt() else 0xFFB9B9C4.toInt()
        text.textSize = 12f * d
        text.textAlign = Paint.Align.CENTER
        text.isFakeBoldText = isSel
        val label = when (mode) { "left" -> "Left"; "right" -> "Right"; else -> "Auto" }
        canvas.drawText(label, w / 2f, h - 8f * d, text)
    }
}

class FakeHomeDrawable(private val d: Float) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat(); val h = b.height().toFloat()
        p.shader = LinearGradient(0f, 0f, w, h, intArrayOf(0xFF3A2B5E.toInt(), 0xFF1B1B3A.toInt(), 0xFF10203A.toInt()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(b, p)
        p.shader = RadialGradient(w * 0.85f, h * 0.1f, w * 0.6f, 0x55D9B8FF.toInt(), 0x00D9B8FF, Shader.TileMode.CLAMP)
        canvas.drawRect(b, p)
        p.shader = null
        // fake status bar
        t.color = 0xCCFFFFFF.toInt()
        t.textSize = 11f * d
        t.textAlign = Paint.Align.RIGHT
        canvas.drawText("9:41", w - 16f * d, 20f * d, t)
        // fake app icons grid
        val cols = 4
        val pad = w * 0.10f
        val cell = (w - pad * 2) / cols
        val iconSize = cell * 0.52f
        val colors = intArrayOf(0x66FF8FB8.toInt(), 0x668FA9FF.toInt(), 0x6677E0C6.toInt(), 0x66FFD28F.toInt(), 0x66C59BFF.toInt(), 0x66FF9F7A.toInt())
        var idx = 0
        for (r in 0..2) {
            for (c in 0..cols - 1) {
                if (r == 0 && c == 0) continue
                val cx = pad + cell * c + cell / 2f
                val cy = 26f * d + 30f * d + r * cell * 0.92f
                p.color = colors[idx % colors.size]
                canvas.drawRoundRect(cx - iconSize / 2f, cy - iconSize / 2f, cx + iconSize / 2f, cy + iconSize / 2f, iconSize * 0.28f, iconSize * 0.28f, p)
                idx++
            }
        }
        // dock
        p.color = 0x2EFFFFFF
        canvas.drawRoundRect(w * 0.08f, h - 46f * d, w * 0.92f, h - 10f * d, 18f * d, 18f * d, p)
        for (i in 0..3) {
            val cx = w * 0.08f + (w * 0.84f) * (i + 0.5f) / 4f
            val cy = h - 28f * d
            p.color = colors[(i + 2) % colors.size]
            canvas.drawRoundRect(cx - 14f * d, cy - 14f * d, cx + 14f * d, cy + 14f * d, 10f * d, 10f * d, p)
        }
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
