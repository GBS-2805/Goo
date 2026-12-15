package com.goo.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

class NoteCard(
    private val service: GooService,
    private val wm: WindowManager,
    private val prefs: SharedPreferences
) {
    private val ctx: Context get() = service
    private val density = ctx.resources.displayMetrics.density
    private val shadowPx = dp(22)

    private var root: FrameLayout? = null
    private var lp: WindowManager.LayoutParams? = null
    private var paper: FrameLayout? = null
    private var edit: EditText? = null
    private var pageLabel: TextView? = null
    private var controls = mutableListOf<View>()

    private var cardX = 0
    private var cardY = 0
    private var cardW = 0
    private var cardH = 0

    private var curPage = 0
    private var pageCount = 1
    private var loading = false
    private var closing = false

    var isOpen = false
        private set

    var onTouchAt: ((Float, Float) -> Unit)? = null
    var onClosed: (() -> Unit)? = null

    fun dp(v: Number): Int = (v.toFloat() * density + 0.5f).toInt()

    private inner class NoteRoot(c: Context) : FrameLayout(c) {
        var downRawX = 0f
        var downRawY = 0f
        var lastRawX = 0f
        var lastRawY = 0f
        var moved = false
        var handling = false
        val slop = ViewConfiguration.get(c).scaledTouchSlop

        private fun inControl(ev: MotionEvent): Boolean {
            val loc = IntArray(2)
            for (v in controls) {
                if (v.visibility != View.VISIBLE) continue
                v.getLocationOnScreen(loc)
                if (ev.rawX >= loc[0] && ev.rawX <= loc[0] + v.width &&
                    ev.rawY >= loc[1] && ev.rawY <= loc[1] + v.height) return true
            }
            return false
        }

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (inControl(ev)) {
                        handling = false
                        return super.dispatchTouchEvent(ev)
                    }
                    handling = true
                    moved = false
                    downRawX = ev.rawX; downRawY = ev.rawY
                    lastRawX = ev.rawX; lastRawY = ev.rawY
                    onTouchAt?.invoke(ev.rawX, ev.rawY)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!handling) return super.dispatchTouchEvent(ev)
                    val dx = ev.rawX - lastRawX
                    val dy = ev.rawY - lastRawY
                    lastRawX = ev.rawX; lastRawY = ev.rawY
                    if (!moved && Math.hypot((ev.rawX - downRawX).toDouble(), (ev.rawY - downRawY).toDouble()) > slop) moved = true
                    if (moved) {
                        moveNoteBy(dx.toInt(), dy.toInt())
                        onTouchAt?.invoke(ev.rawX, ev.rawY)
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (!handling) return super.dispatchTouchEvent(ev)
                    handling = false
                    if (!moved) {
                        focusAndType()
                    }
                    saveGeometry()
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (!handling) return super.dispatchTouchEvent(ev)
                    handling = false
                    return true
                }
            }
            return super.dispatchTouchEvent(ev)
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                requestClose()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
    }

    private class DotGridDrawable(
        private val bg: Int,
        private val dot: Int,
        private val spacing: Float,
        private val radius: Float,
        private val corner: Float
    ) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas: Canvas) {
            val b = bounds
            p.color = bg
            canvas.drawRoundRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), corner, corner, p)
            canvas.save()
            canvas.clipRect(b)
            p.color = dot
            var y = b.top + spacing * 0.5f
            var row = 0
            while (y < b.bottom + spacing) {
                var x = b.left + spacing * 0.5f + if (row % 2 == 0) 0f else 0f
                while (x < b.right + spacing) {
                    canvas.drawCircle(x, y, radius, p)
                    x += spacing
                }
                y += spacing
                row++
            }
            canvas.restore()
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private class GripView(c: Context) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            bg.color = 0xFFE6E1D9.toInt()
            canvas.drawCircle(w / 2f, h / 2f, min(w, h) / 2f, bg)
            p.color = 0xFF8E8899.toInt()
            p.strokeWidth = w * 0.075f
            p.strokeCap = Paint.Cap.ROUND
            for (i in 0..1) {
                val o = w * (0.14f + i * 0.2f)
                canvas.drawLine(w - o - w * 0.2f, h - o, w - o, h - o - w * 0.2f, p)
            }
        }
    }

    private fun circleBg(color: Int, stroke: Int = 0, strokeW: Float = 0f): android.graphics.drawable.GradientDrawable {
        val g = android.graphics.drawable.GradientDrawable()
        g.shape = android.graphics.drawable.GradientDrawable.OVAL
        g.setColor(color)
        if (stroke != 0) g.setStroke(dp(strokeW), stroke)
        return g
    }

    private fun pillBg(color: Int): android.graphics.drawable.GradientDrawable {
        val g = android.graphics.drawable.GradientDrawable()
        g.cornerRadius = dp(20).toFloat()
        g.setColor(color)
        return g
    }

    fun show(blobCx: Float, blobCy: Float) {
        if (isOpen) return
        isOpen = true
        closing = false
        val sw = service.screenW
        val sh = service.screenH
        pageCount = Prefs.pageCount(prefs)
        curPage = Prefs.curPage(prefs).coerceIn(0, pageCount - 1)

        val defW = min(sw - dp(48), dp(340))
        val defH = min((sh * 0.58f).toInt(), dp(430))
        if (Prefs.noteReady(prefs)) {
            cardW = Prefs.noteW(prefs).coerceIn(dp(220), sw - dp(16))
            cardH = Prefs.noteH(prefs).coerceIn(dp(200), sh - dp(40))
            cardX = Prefs.noteX(prefs)
            cardY = Prefs.noteY(prefs)
            if (cardX < 0 || cardX > sw - cardW) cardX = (sw - cardW) / 2
            if (cardY < 0 || cardY > sh - cardH - dp(24)) cardY = max(dp(40), (sh - cardH) / 2)
        } else {
            cardW = defW; cardH = defH
            cardX = (sw - cardW) / 2
            cardY = max(dp(48), (sh - cardH) / 2 - dp(20))
        }

        val r = NoteRoot(ctx)
        r.isFocusable = true
        r.isFocusableInTouchMode = true
        r.clipChildren = false

        val pf = FrameLayout(ctx)
        val corner = dp(26).toFloat()
        val bgd = android.graphics.drawable.GradientDrawable()
        bgd.cornerRadius = corner
        bgd.setColor(0xFFEFEAE3.toInt())
        pf.background = bgd
        pf.clipToOutline = true
        pf.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, corner)
            }
        }
        pf.elevation = dp(10).toFloat()
        val pfp = FrameLayout.LayoutParams(cardW, cardH)
        pfp.leftMargin = shadowPx
        pfp.topMargin = shadowPx
        r.addView(pf, pfp)
        paper = pf

        val e = EditText(ctx)
        e.background = DotGridDrawable(0xFFEFEAE3.toInt(), 0xFFB4ABDF.toInt(), dp(26).toFloat(), dp(1.15f).toFloat(), corner)
        e.setTextColor(Prefs.INK)
        e.setHintTextColor(0xFFA39CC8.toInt())
        e.hint = "Tap the paper to write…"
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        e.setLineSpacing(dp(3).toFloat(), 1.22f)
        e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        e.gravity = Gravity.TOP or Gravity.START
        e.isFocusable = true
        e.isFocusableInTouchMode = true
        e.setPadding(dp(22), dp(68), dp(22), dp(70))
        e.isCursorVisible = true
        e.letterSpacing = 0.01f
        loading = true
        e.setText(Prefs.pageText(prefs, curPage))
        loading = false
        e.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (loading || closing) return
                Prefs.setPageText(prefs, curPage, s?.toString() ?: "")
            }
        })
        pf.addView(e, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        edit = e

        // Round grey "−" close handle at top-left
        val close = TextView(ctx)
        close.text = "−"
        close.setTextColor(0xFF34313C.toInt())
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        close.gravity = Gravity.CENTER
        close.background = circleBg(0xFFBDB8B0.toInt())
        close.elevation = dp(4).toFloat()
        close.contentDescription = "Close note"
        close.setOnClickListener { requestClose() }
        val cp = FrameLayout.LayoutParams(dp(40), dp(40), Gravity.TOP or Gravity.START)
        cp.leftMargin = dp(12); cp.topMargin = dp(12)
        pf.addView(close, cp)
        controls.add(close)

        // Page bar: prev, label, next, add
        val bar = LinearLayout(ctx)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.background = pillBg(0xFFE4DDD3.toInt())
        bar.elevation = dp(3).toFloat()
        val pad = dp(4)
        bar.setPadding(pad, 0, pad, 0)

        val prev = TextView(ctx)
        prev.text = "‹"
        prev.setTextColor(Prefs.INK)
        prev.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
        prev.gravity = Gravity.CENTER
        prev.contentDescription = "Previous page"
        prev.setOnClickListener { switchPage(curPage - 1) }
        bar.addView(prev, LinearLayout.LayoutParams(dp(36), dp(36)))

        val label = TextView(ctx)
        label.setTextColor(Prefs.INK)
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        label.gravity = Gravity.CENTER
        label.contentDescription = "Page"
        bar.addView(label, LinearLayout.LayoutParams(dp(46), dp(36)))

        val next = TextView(ctx)
        next.text = "›"
        next.setTextColor(Prefs.INK)
        next.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
        next.gravity = Gravity.CENTER
        next.contentDescription = "Next page"
        next.setOnClickListener { switchPage(curPage + 1) }
        bar.addView(next, LinearLayout.LayoutParams(dp(36), dp(36)))

        val add = TextView(ctx)
        add.text = "+"
        add.setTextColor(Prefs.INK)
        add.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        add.gravity = Gravity.CENTER
        add.contentDescription = "Add page"
        add.setOnClickListener { addPage() }
        bar.addView(add, LinearLayout.LayoutParams(dp(36), dp(36)))

        pageLabel = label
        val bp = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, dp(38), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        bp.bottomMargin = dp(12)
        pf.addView(bar, bp)
        updatePageBar()
        controls.add(bar)

        // Round light-grey resize grip at bottom-right
        val grip = GripView(ctx)
        grip.contentDescription = "Resize note"
        grip.elevation = dp(3).toFloat()
        val gp = FrameLayout.LayoutParams(dp(40), dp(40), Gravity.BOTTOM or Gravity.END)
        gp.rightMargin = dp(12); gp.bottomMargin = dp(12)
        pf.addView(grip, gp)
        controls.add(grip)
        var startW = 0; var startH = 0; var downX = 0f; var downY = 0f
        grip.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startW = cardW; startH = cardH
                    downX = ev.rawX; downY = ev.rawY
                    onTouchAt?.invoke(ev.rawX, ev.rawY)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val nw = (startW + (ev.rawX - downX)).toInt()
                    val nh = (startH + (ev.rawY - downY)).toInt()
                    resizeNote(nw, nh)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    saveGeometry()
                    true
                }
                else -> true
            }
        }

        root = r
        val params = WindowManager.LayoutParams(
            cardW + shadowPx * 2,
            cardH + shadowPx * 2,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = cardX - shadowPx
        params.y = cardY - shadowPx
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        lp = params
        wm.addView(r, params)
        r.requestFocus()

        // grow out of the blob
        val px = (blobCx - params.x).coerceIn(0f, r.width.toFloat().coerceAtLeast(1f))
        val py = (blobCy - params.y).coerceIn(0f, r.height.toFloat().coerceAtLeast(1f))
        r.pivotX = px
        r.pivotY = py
        r.scaleX = 0.2f; r.scaleY = 0.2f
        r.alpha = 0f
        r.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(280)
            .setInterpolator(OvershootInterpolator(0.7f)).start()
    }

    private fun updatePageBar() {
        pageLabel?.text = "${curPage + 1}/${pageCount}"
        edit?.hint = if (curPage == 0) "Tap the paper to write…" else "Page ${curPage + 1}…"
    }

    private fun focusAndType() {
        val e = edit ?: return
        e.requestFocus()
        val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(e, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun switchPage(to: Int) {
        if (to < 0 || to >= pageCount || to == curPage) return
        Prefs.setPageText(prefs, curPage, edit?.text?.toString() ?: "")
        curPage = to
        prefs.edit().putInt(Prefs.K_CUR_PAGE, curPage).apply()
        loading = true
        edit?.setText(Prefs.pageText(prefs, curPage))
        edit?.setSelection(edit?.text?.length ?: 0)
        loading = false
        updatePageBar()
        if (edit?.hasFocus() == true) focusAndType()
    }

    private fun addPage() {
        if (pageCount >= 20) return
        Prefs.setPageText(prefs, curPage, edit?.text?.toString() ?: "")
        pageCount++
        prefs.edit().putInt(Prefs.K_PAGE_COUNT, pageCount).apply()
        curPage = pageCount - 1
        prefs.edit().putInt(Prefs.K_CUR_PAGE, curPage).apply()
        loading = true
        edit?.setText("")
        loading = false
        loading = true
        edit?.setText(Prefs.pageText(prefs, curPage))
        loading = false
        updatePageBar()
        focusAndType()
        edit?.setSelection(edit?.text?.length ?: 0)
    }

    private fun moveNoteBy(dx: Int, dy: Int) {
        val l = lp ?: return
        val r = root ?: return
        val sw = service.screenW; val sh = service.screenH
        val minX = shadowPx - dp(6)
        val maxX = sw - cardW - shadowPx + dp(6)
        val minY = shadowPx
        val maxY = sh - cardH - shadowPx - dp(10)
        l.x = (l.x + dx).coerceIn(minX, max(0, maxX))
        l.y = (l.y + dy).coerceIn(minY, max(0, maxY))
        cardX = l.x + shadowPx
        cardY = l.y + shadowPx
        wm.updateViewLayout(r, l)
    }

    private fun resizeNote(nw: Int, nh: Int) {
        val sw = service.screenW; val sh = service.screenH
        val l = lp ?: return
        val r = root ?: return
        val newW = nw.coerceIn(dp(220), max(dp(220), sw - shadowPx * 2 - 8))
        val newH = nh.coerceIn(dp(190), max(dp(190), sh - shadowPx * 2 - dp(30)))
        if (newW == cardW && newH == cardH) return
        cardW = newW; cardH = newH
        l.width = cardW + shadowPx * 2
        l.height = cardH + shadowPx * 2
        // keep it on screen
        l.x = l.x.coerceIn(shadowPx - dp(6), max(0, sw - cardW - shadowPx + dp(6)))
        l.y = l.y.coerceIn(shadowPx, max(0, sh - cardH - shadowPx - dp(10)))
        cardX = l.x + shadowPx; cardY = l.y + shadowPx
        wm.updateViewLayout(r, l)
    }

    fun saveGeometry() {
        if (!isOpen) return
        prefs.edit()
            .putInt(Prefs.K_NOTE_X, cardX)
            .putInt(Prefs.K_NOTE_Y, cardY)
            .putInt(Prefs.K_NOTE_W, cardW)
            .putInt(Prefs.K_NOTE_H, cardH)
            .putBoolean(Prefs.K_NOTE_READY, true)
            .apply()
        Prefs.setPageText(prefs, curPage, edit?.text?.toString() ?: "")
        prefs.edit().putInt(Prefs.K_CUR_PAGE, curPage).apply()
    }

    private fun hideKeyboard() {
        val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        edit?.let { imm.hideSoftInputFromWindow(it.windowToken, 0) }
    }

    fun requestClose() {
        if (!isOpen || closing) return
        closing = true
        saveGeometry()
        hideKeyboard()
        val r = root ?: run { isOpen = false; closing = false; onClosed?.invoke(); return }
        val l = lp
        r.animate().scaleX(0.18f).scaleY(0.18f).alpha(0f).setDuration(220)
            .setInterpolator(DecelerateInterpolator())
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    dismissNow()
                }
            }).start()
        // fallback in case the animator is cancelled
        r.postDelayed({ if (isOpen) dismissNow() }, 420)
        if (l != null) r.invalidate()
    }

    fun dismissNow() {
        if (!isOpen && root == null) return
        saveGeometry()
        hideKeyboard()
        root?.let { runCatching { wm.removeView(it) } }
        root = null; lp = null; paper = null; edit = null; pageLabel = null
        controls.clear()
        isOpen = false
        closing = false
        onClosed?.invoke()
    }
}

private typealias ViewOutlineProvider = android.view.ViewOutlineProvider
