package com.goo.app

import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView

class ColorPickerDialog(
    context: Context,
    private val title: String,
    initial: Int,
    private val onLive: (Int) -> Unit
) : Dialog(context) {

    private val view: PickerView

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window?.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window?.setDimAmount(0.65f)
        view = PickerView(context, initial, onLive)
        setContentView(view)
    }

    private inner class PickerView(c: Context, initial: Int, private val onLive: (Int) -> Unit) : ViewGroup(c) {
        private val d = c.resources.displayMetrics.density
        private var hue = 0f
        private var sat = 0f
        private var value = 1f
        private var color = initial
        private var hueRgb = 0xFF8A6BD8.toInt()

        private val card = Paint(Paint.ANTI_ALIAS_FLAG)
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG)
        private val text = Paint(Paint.ANTI_ALIAS_FLAG)
        private val square = RectF()
        private val hueBar = RectF()
        private val previewRect = RectF()
        private val hex: EditText
        private val done: TextView
        private var updating = false
        private var active = 0 // 0 none, 1 square, 2 hue
        private val hueColors = intArrayOf(
            0xFFFF0000.toInt(), 0xFFFFFF00.toInt(), 0xFF00FF00.toInt(), 0xFF00FFFF.toInt(),
            0xFF0000FF.toInt(), 0xFFFF00FF.toInt(), 0xFFFF0000.toInt()
        )

        init {
            setWillNotDraw(false)
            val hsv = FloatArray(3)
            Color.colorToHSV(initial, hsv)
            hue = hsv[0]; sat = hsv[1]; value = hsv[2]
            hueRgb = Color.HSVToColor(floatArrayOf(hue, 1f, 1f))

            hex = EditText(c)
            hex.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            hex.setTextColor(Color.WHITE)
            hex.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            hex.setSelection(hex.text.length)
            val bg = android.graphics.drawable.GradientDrawable()
            bg.cornerRadius = 12f * d
            bg.setColor(0xFF26262F.toInt())
            bg.setStroke((1f * d).toInt(), 0xFF3A3A48.toInt())
            hex.background = bg
            hex.setPadding((12f * d).toInt(), 0, (12f * d).toInt(), 0)
            hex.isSingleLine = true
            hex.imeOptions = EditorInfo.IME_ACTION_DONE
            hex.contentDescription = "Hex colour"
            hex.setText(Prefs.hex(initial))
            hex.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (updating) return
                    val raw = s?.toString()?.trim() ?: return
                    val h = raw.removePrefix("#")
                    if (h.length != 6) return
                    val v = h.toLongOrNull(16) ?: return
                    val col = (0xFF000000L or v).toInt()
                    val hsv = FloatArray(3)
                    Color.colorToHSV(col, hsv)
                    hue = hsv[0]; sat = hsv[1]; value = hsv[2]
                    hueRgb = Color.HSVToColor(floatArrayOf(hue, 1f, 1f))
                    color = col
                    onLive(color)
                    invalidate()
                }
            })
            addView(hex)

            done = TextView(c)
            done.text = "DONE"
            done.setTextColor(0xFF1B0E14.toInt())
            done.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            done.letterSpacing = 0.12f
            done.typeface = android.graphics.Typeface.DEFAULT_BOLD
            done.gravity = android.view.Gravity.CENTER
            val dbg = android.graphics.drawable.GradientDrawable()
            dbg.cornerRadius = 23f * d
            dbg.setColor(0xFFFF5C93.toInt())
            done.background = dbg
            done.contentDescription = "Done colour"
            done.isClickable = true
            done.setOnClickListener { dismiss() }
            addView(done)
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = (336f * d).toInt()
            val sq = w - (56f * d).toInt()
            val h = ((64f * d) + sq + (26f * d) + (22f * d) + (22f * d) + (46f * d) + (24f * d)).toInt()
            setMeasuredDimension(w, h)
            val wf = w.toFloat()
            val sqLeft = 28f * d
            val sqTop = 58f * d
            val sqF = wf - 56f * d
            square.set(sqLeft, sqTop, sqLeft + sqF, sqTop + sqF)
            hueBar.set(sqLeft, square.bottom + 22f * d, wf - sqLeft, square.bottom + 44f * d)
            val rowTop = hueBar.bottom + 18f * d
            previewRect.set(sqLeft, rowTop, sqLeft + 40f * d, rowTop + 40f * d)
            hex.measure(MeasureSpec.makeMeasureSpec((116f * d).toInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec((46f * d).toInt(), MeasureSpec.EXACTLY))
            done.measure(MeasureSpec.makeMeasureSpec((108f * d).toInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec((46f * d).toInt(), MeasureSpec.EXACTLY))
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val w = width.toFloat()
            val rowTop = (hueBar.bottom + 16f * d).toInt()
            val hexLeft = (80f * d).toInt()
            hex.layout(hexLeft, rowTop, hexLeft + hex.measuredWidth, rowTop + hex.measuredHeight)
            val doneLeft = w.toInt() - (28f * d).toInt() - done.measuredWidth
            done.layout(doneLeft, rowTop, doneLeft + done.measuredWidth, rowTop + done.measuredHeight)
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            card.color = 0xFF1C1C23.toInt()
            canvas.drawRoundRect(0f, 0f, w, h, 28f * d, 28f * d, card)
            card.style = Paint.Style.STROKE
            card.strokeWidth = 1.5f * d
            card.color = 0xFF30303B.toInt()
            canvas.drawRoundRect(0.75f * d, 0.75f * d, w - 0.75f * d, h - 0.75f * d, 28f * d, 28f * d, card)
            card.style = Paint.Style.FILL

            text.color = 0xFF9A9AA7.toInt()
            text.textSize = 12f * d
            text.letterSpacing = 0.16f
            text.isFakeBoldText = true
            text.textAlign = Paint.Align.LEFT
            canvas.drawText(title, 28f * d, 36f * d, text)

            // saturation / value square
            val sqPath = android.graphics.Path()
            sqPath.addRoundRect(square, 16f * d, 16f * d, android.graphics.Path.Direction.CW)
            canvas.save()
            canvas.clipPath(sqPath)
            paint.shader = LinearGradient(square.left, 0f, square.right, 0f, Color.WHITE, hueRgb, Shader.TileMode.CLAMP)
            canvas.drawRect(square, paint)
            paint.shader = LinearGradient(0f, square.top, 0f, square.bottom, 0x00000000, 0xFF000000.toInt(), Shader.TileMode.CLAMP)
            canvas.drawRect(square, paint)
            paint.shader = null
            canvas.restore()
            // square frame
            card.style = Paint.Style.STROKE; card.strokeWidth = 1f * d; card.color = 0xFF34343F.toInt()
            canvas.drawRoundRect(square, 16f * d, 16f * d, card)
            card.style = Paint.Style.FILL

            // ring cursor in the square
            val cx = square.left + sat * square.width()
            val cy = square.top + (1f - value) * square.height()
            ring.style = Paint.Style.STROKE
            ring.strokeWidth = 3f * d
            ring.color = 0x66000000
            canvas.drawCircle(cx, cy, 10f * d, ring)
            ring.color = Color.WHITE
            canvas.drawCircle(cx, cy, 10f * d, ring)
            ring.strokeWidth = 1f * d
            ring.color = 0x44FFFFFF
            canvas.drawCircle(cx, cy, 13f * d, ring)
            ring.style = Paint.Style.FILL

            // hue slider
            val hx = hueBar.left + (hue / 360f) * hueBar.width()
            val hcy = hueBar.centerY()
            val huePath = android.graphics.Path()
            huePath.addRoundRect(hueBar, 9f * d, 9f * d, android.graphics.Path.Direction.CW)
            canvas.save()
            canvas.clipPath(huePath)
            paint.shader = LinearGradient(hueBar.left, 0f, hueBar.right, 0f, hueColors, null, Shader.TileMode.CLAMP)
            canvas.drawRect(hueBar, paint)
            paint.shader = null
            canvas.restore()
            ring.style = Paint.Style.STROKE
            ring.strokeWidth = 3.5f * d
            ring.color = 0x66000000
            canvas.drawCircle(hx, hcy, 9f * d, ring)
            ring.color = Color.WHITE
            canvas.drawCircle(hx, hcy, 9f * d, ring)
            ring.style = Paint.Style.FILL

            // preview swatch
            paint.color = color
            canvas.drawCircle(previewRect.centerX(), previewRect.centerY(), 17f * d, paint)
            ring.style = Paint.Style.STROKE
            ring.strokeWidth = 2f * d
            ring.color = 0x55FFFFFF
            canvas.drawCircle(previewRect.centerX(), previewRect.centerY(), 17f * d, ring)
            ring.style = Paint.Style.FILL
        }

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            // let the hex box and DONE button handle their own touches
            val x = ev.x; val y = ev.y
            val inHex = x >= hex.left && x <= hex.right && y >= hex.top && y <= hex.bottom
            val inDone = x >= done.left && x <= done.right && y >= done.top && y <= done.bottom
            if (inHex || inDone) return super.dispatchTouchEvent(ev)
            handlePickerTouch(ev)
            return true
        }

        private fun handlePickerTouch(ev: MotionEvent) {
            val x = ev.x; val y = ev.y
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val touchSq = x >= square.left - 14f * d && x <= square.right + 14f * d && y >= square.top - 14f * d && y <= square.bottom + 14f * d
                    val touchHue = x >= hueBar.left - 14f * d && x <= hueBar.right + 14f * d && y >= hueBar.top - 16f * d && y <= hueBar.bottom + 16f * d
                    active = when {
                        touchSq -> 1
                        touchHue -> 2
                        else -> 0
                    }
                    if (active != 0) updateFromTouch(x, y)
                }
                MotionEvent.ACTION_MOVE -> if (active != 0) updateFromTouch(x, y)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> active = 0
            }
        }

        private fun updateFromTouch(x: Float, y: Float) {
            if (active == 1) {
                sat = ((x - square.left) / square.width()).coerceIn(0f, 1f)
                value = (1f - (y - square.top) / square.height()).coerceIn(0f, 1f)
            } else if (active == 2) {
                hue = ((x - hueBar.left) / hueBar.width()).coerceIn(0f, 1f) * 360f
                if (hue >= 360f) hue = 359.9f
                hueRgb = Color.HSVToColor(floatArrayOf(hue, 1f, 1f))
            }
            color = Color.HSVToColor(floatArrayOf(hue, sat, value))
            onLive(color)
            updating = true
            hex.setText(Prefs.hex(color))
            hex.setSelection(hex.text.length)
            updating = false
            invalidate()
        }
    }
}
