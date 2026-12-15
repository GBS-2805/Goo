package com.goo.app

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

class SettingsActivity : Activity(), SharedPreferences.OnSharedPreferenceChangeListener {

    companion object {
        const val BG = 0xFF0E0E11.toInt()
        const val CARD = 0xFF1B1B21.toInt()
        const val CARD2 = 0xFF26262F.toInt()
        const val TRACK = 0xFF353540.toInt()
        const val GREY = 0xFF8E8E9B.toInt()
        const val LABEL = 0xFFF4F4F7.toInt()
        const val PINK = 0xFFFF5C93.toInt()
        const val DARK_TEXT = 0xFF1B0E14.toInt()
    }

    private lateinit var prefs: SharedPreferences
    private lateinit var content: LinearLayout
    private lateinit var navBtn: TextView
    private var previewBlob: BlobView? = null
    private var showPill: TextView? = null
    private var settingsPage = false
    private var pendingStart = false
    private val updaters = mutableListOf<() -> Unit>()

    private val d: Float get() = resources.displayMetrics.density
    private fun dp(v: Number): Int = (v.toFloat() * d + 0.5f).toInt()
    private fun sp(v: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs.sp(this)
        window.statusBarColor = BG
        window.navigationBarColor = BG

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(BG)
        root.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(22), dp(18), dp(22), dp(6))
        val title = TextView(this)
        title.text = "Goo"
        title.setTextColor(Color.WHITE)
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32f)
        title.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        title.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        header.addView(title)

        navBtn = TextView(this)
        navBtn.setTextColor(0xFFCFCFDA.toInt())
        navBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        navBtn.setPadding(dp(14), dp(10), dp(14), dp(10))
        navBtn.setOnClickListener {
            settingsPage = !settingsPage
            rebuild()
        }
        header.addView(navBtn)
        root.addView(header)

        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        scroll.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(16), dp(4), dp(16), dp(36))
        scroll.addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll)
        setContentView(root)

        rebuild()
    }

    override fun onResume() {
        super.onResume()
        prefs.registerOnSharedPreferenceChangeListener(this)
        if (pendingStart) {
            pendingStart = false
            if (Settings.canDrawOverlays(this)) startGoo()
        }
        refreshUI()
    }

    override fun onPause() {
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        super.onPause()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        runOnUiThread { refreshUI() }
    }

    private fun refreshUI() {
        updaters.toList().forEach { runCatching { it() } }
    }

    // ---------- navigation ----------

    private fun rebuild() {
        updaters.clear()
        previewBlob = null
        showPill = null
        content.removeAllViews()
        navBtn.text = if (settingsPage) "‹ Back" else "Settings"
        navBtn.contentDescription = if (settingsPage) "Back to Goo settings" else "Open Settings page"
        if (settingsPage) buildSettingsPage() else buildMain()
        refreshUI()
    }

    // ---------- shared building blocks ----------

    private fun section(title: String) {
        val t = TextView(this)
        t.text = title
        t.setTextColor(GREY)
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        t.letterSpacing = 0.18f
        t.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        t.setPadding(dp(8), dp(18), dp(8), dp(8))
        content.addView(t)
    }

    private fun card(block: LinearLayout.() -> Unit): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.setPadding(dp(16), dp(8), dp(16), dp(8))
        val g = GradientDrawable()
        g.cornerRadius = dp(24).toFloat()
        g.setColor(CARD)
        c.background = g
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(4)
        c.layoutParams = lp
        c.block()
        content.addView(c)
        return c
    }

    private fun label(text: String, size: Float = 15f, color: Int = LABEL): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextColor(color)
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        return t
    }

    private fun divider(parent: LinearLayout) {
        val v = View(this)
        v.setBackgroundColor(0xFF2A2A34.toInt())
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
        lp.topMargin = dp(2); lp.bottomMargin = dp(2)
        v.layoutParams = lp
        parent.addView(v)
    }

    private fun pillBg(fill: Int, stroke: Int? = null): GradientDrawable {
        val g = GradientDrawable()
        g.cornerRadius = dp(999).toFloat()
        g.setColor(fill)
        if (stroke != null) g.setStroke(dp(1.2f), stroke)
        return g
    }

    private fun switchRow(parent: LinearLayout, title: String, key: String, def: Boolean, custom: ((Boolean, ToggleView) -> Unit)? = null) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(9), 0, dp(9))
        row.minimumHeight = dp(46)
        val l = label(title)
        l.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        row.addView(l)
        val toggle = ToggleView(this)
        toggle.contentDescription = title
        val cb: (Boolean) -> Unit = { on ->
            if (custom != null) custom(on, toggle) else {
                prefs.edit().putBoolean(key, on).apply()
                refreshPreview()
            }
        }
        toggle.setOn(prefs.getBoolean(key, def), false, cb)
        toggle.setOnClickListener { prefs.getBoolean(key, def) }
        row.addView(toggle)
        parent.addView(row)
        updaters.add {
            val cur = prefs.getBoolean(key, def)
            if (toggle.checked != cur || toggle.isEnabled) toggle.setOn(cur, true, cb)
        }
    }

    private fun sliderRow(parent: LinearLayout, title: String, key: String, min: Int, max: Int, def: Int, unit: String, onChange: (() -> Unit)? = null) {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(0, dp(8), 0, dp(4))
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val l = label(title)
        l.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        top.addView(l)
        val valLabel = label("", 13f, GREY)
        top.addView(valLabel)
        wrap.addView(top)

        val sb = SeekBar(this)
        sb.max = max - min
        sb.progress = prefs.getInt(key, def).coerceIn(min, max) - min
        sb.progressTintList = ColorStateList.valueOf(PINK)
        sb.progressBackgroundTintList = ColorStateList.valueOf(TRACK)
        sb.thumbTintList = ColorStateList.valueOf(PINK)
        sb.setPadding(0, dp(6), 0, dp(6))
        sb.contentDescription = title
        wrap.addView(sb)
        parent.addView(wrap)
        val unitText = if (unit.startsWith(" ")) unit else unit
        val showValue = { v: Int ->
            valLabel.text = when (key) {
                Prefs.K_BLINK -> "$v s"
                Prefs.K_SIZE -> "$v dp"
                else -> "$v%"
            }
        }
        showValue(sb.progress + min)
        updaters.add {
            val cur = prefs.getInt(key, def).coerceIn(min, max)
            if (sb.progress != cur - min) sb.progress = cur - min
            showValue(cur)
        }
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val v = progress + min
                showValue(v)
                prefs.edit().putInt(key, v).apply()
                refreshPreview()
                onChange?.invoke()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
    }

    private fun pillRow(parent: LinearLayout, title: String, key: String, def: String, options: List<Pair<String, String>>) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(9), 0, dp(9))
        val l = label(title)
        l.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        row.addView(l)
        val group = LinearLayout(this)
        group.orientation = LinearLayout.HORIZONTAL
        group.gravity = Gravity.CENTER_VERTICAL
        val pills = mutableListOf<Pair<TextView, String>>()
        for ((i, opt) in options.withIndex()) {
            val p = TextView(this)
            p.text = opt.second
            p.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            p.gravity = Gravity.CENTER
            p.setPadding(dp(13), dp(7), dp(13), dp(7))
            p.contentDescription = "$title ${opt.second}"
            if (i > 0) {
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.leftMargin = dp(6)
                p.layoutParams = lp
            }
            p.setOnClickListener {
                prefs.edit().putString(key, opt.first).apply()
                refreshPreview()
            }
            group.addView(p)
            pills.add(p to opt.first)
        }
        row.addView(group)
        parent.addView(row)
        val style = {
            val cur = prefs.getString(key, def) ?: def
            for ((p, v) in pills) {
                val sel = v == cur
                p.background = pillBg(if (sel) PINK else CARD2, if (sel) null else 0xFF34343F.toInt())
                p.setTextColor(if (sel) DARK_TEXT else Color.WHITE)
                p.typeface = Typeface.create("sans-serif", if (sel) Typeface.BOLD else Typeface.NORMAL)
            }
        }
        style()
        updaters.add { style() }
    }

    // ---------- main Goo page ----------

    private fun buildMain() {
        addPreviewCard()

        section("COLOUR")
        card {
            swatchRow(this, "RAMP", Prefs.K_RAMP, Prefs.RAMP_DEFAULT, Prefs.RAMP_PRESETS, false)
            divider(this)
            swatchRow(this, "EYES", Prefs.K_EYES, Prefs.EYES_DEFAULT, Prefs.EYES_PRESETS, true)
        }

        section("FRIEND")
        card {
            pillRow(this, "Eyes", Prefs.K_EYES_STYLE, "round", listOf("round" to "Round", "soft" to "Soft", "wide" to "Wide"))
            divider(this)
            sliderRow(this, "Blink rate", Prefs.K_BLINK, 1, 12, 4, " s")
            divider(this)
            switchRow(this, "Sleeps when idle", Prefs.K_SLEEP, true)
            divider(this)
            switchRow(this, "Squint on drag", Prefs.K_SQUINT, true)
            divider(this)
            switchRow(this, "Follows taps", Prefs.K_FOLLOW, true)
            divider(this)
            switchRow(this, "Haptics", Prefs.K_HAPTICS, true)
        }

        section("LOOK")
        card {
            sliderRow(this, "Grain", Prefs.K_GRAIN, 0, 100, 35, "%")
        }

        section("PHYSICS")
        card {
            sliderRow(this, "Stretch", Prefs.K_STRETCH, 0, 100, 60, "%")
            divider(this)
            sliderRow(this, "Give", Prefs.K_GIVE, 0, 100, 50, "%")
        }

        section("PLACEMENT")
        card {
            pillRow(this, "Edge side", Prefs.K_EDGE_MODE, "auto", listOf("left" to "Left", "right" to "Right", "auto" to "Auto"))
            divider(this)
            edgePictures(this)
            divider(this)
            sliderRow(this, "Size", Prefs.K_SIZE, 36, 84, 56, " dp")
        }
    }

    private fun addPreviewCard() {
        val cardView = FrameLayout(this)
        cardView.background = FakeHomeDrawable(d)
        cardView.clipToOutline = true
        cardView.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, dp(26).toFloat())
            }
        }
        cardView.elevation = dp(6).toFloat()
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(204))
        lp.topMargin = dp(10)
        lp.bottomMargin = dp(4)
        cardView.layoutParams = lp

        val tag = TextView(this)
        tag.text = "PREVIEW • LIVE"
        tag.setTextColor(0xFFEDE7FA.toInt())
        tag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        tag.letterSpacing = 0.16f
        tag.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        val tp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START)
        tp.leftMargin = dp(16); tp.topMargin = dp(14)
        cardView.addView(tag, tp)

        val blob = BlobView(this)
        blob.previewMode = true
        blob.applyPrefs(prefs)
        val initialEdge = if (Prefs.edgeMode(prefs) == "left") "left" else "right"
        blob.edge = initialEdge
        blob.contentDescription = "Live preview blob"
        val bsz = dp(90)
        val blp = FrameLayout.LayoutParams(bsz, bsz, (if (initialEdge == "left") Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL)
        if (initialEdge == "left") blp.leftMargin = -bsz / 2 else blp.rightMargin = -bsz / 2
        cardView.addView(blob, blp)
        previewBlob = blob

        val pill = TextView(this)
        pill.text = "START GOO"
        pill.setTextColor(DARK_TEXT)
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        pill.letterSpacing = 0.1f
        pill.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        pill.gravity = Gravity.CENTER
        pill.setPadding(dp(16), dp(9), dp(16), dp(9))
        pill.background = pillBg(PINK)
        pill.elevation = dp(4).toFloat()
        pill.contentDescription = "Start or hide Goo"
        pill.setOnClickListener { toggleGoo() }
        val pp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END)
        pp.rightMargin = dp(14); pp.bottomMargin = dp(14)
        cardView.addView(pill, pp)
        showPill = pill

        content.addView(cardView)
        updaters.add { refreshPreview() }
    }

    private fun refreshPreview() {
        val blob = previewBlob ?: return
        blob.applyPrefs(prefs)
        val left = Prefs.edgeMode(prefs) == "left"
        val newEdge = if (left) "left" else "right"
        blob.edge = newEdge
        val lpv = blob.layoutParams as? FrameLayout.LayoutParams
        if (lpv != null) {
            val bsz = dp(90)
            val wantGrav = (if (left) Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL
            if (lpv.gravity != wantGrav) {
                lpv.gravity = wantGrav
                lpv.leftMargin = if (left) -bsz / 2 else 0
                lpv.rightMargin = if (left) 0 else -bsz / 2
                blob.layoutParams = lpv
            }
        }
        blob.invalidate()
        val running = Prefs.show(prefs) && Settings.canDrawOverlays(this) && isGooServiceRunning()
        showPill?.text = if (running) "HIDE GOO" else "START GOO"
    }

    private fun isGooServiceRunning(): Boolean {
        val am = getSystemService(android.app.ActivityManager::class.java) ?: return false
        @Suppress("DEPRECATION")
        return am.getRunningServices(80).any { it.service.className == GooService::class.java.name }
    }

    private fun swatchRow(parent: LinearLayout, title: String, key: String, def: Int, presets: IntArray, isRing: Boolean) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(9), 0, dp(9))
        val l = label(title, 12f, GREY)
        l.letterSpacing = 0.14f
        l.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        l.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        row.addView(l)
        val sw = SwatchRow(this, presets, isRing) { color, custom ->
            if (custom) {
                ColorPickerDialog(
                    this,
                    if (isRing) "EYES COLOUR" else "RAMP COLOUR",
                    prefs.getInt(key, def)
                ) { c ->
                    prefs.edit().putInt(key, c).apply()
                    refreshPreview()
                }.show()
            } else {
                prefs.edit().putInt(key, color).apply()
                refreshPreview()
            }
        }
        row.addView(sw)
        parent.addView(row)
        updaters.add {
            val cur = prefs.getInt(key, def)
            sw.update(cur)
            if (previewBlob != null) refreshPreview()
        }
    }

    private fun edgePictures(parent: LinearLayout) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(8), 0, dp(10))
        val pics = mutableListOf<Pair<EdgePicView, String>>()
        for ((i, mode) in listOf("left", "right", "auto").withIndex()) {
            val pic = EdgePicView(this)
            pic.contentDescription = "Edge picture $mode"
            val lp = LinearLayout.LayoutParams(0, dp(86), 1f)
            if (i > 0) lp.leftMargin = dp(8)
            pic.layoutParams = lp
            pic.setOnClickListener {
                prefs.edit().putString(Prefs.K_EDGE_MODE, mode).apply()
                refreshPreview()
            }
            row.addView(pic)
            pics.add(pic to mode)
        }
        parent.addView(row)
        val style = {
            val cur = Prefs.edgeMode(prefs)
            val ramp = Prefs.ramp(prefs)
            for ((p, m) in pics) p.setState(m, m == cur, ramp)
        }
        style()
        updaters.add { style() }
    }

    // ---------- Settings page ----------

    private fun buildSettingsPage() {
        section("PHONE")
        card {
            switchRow(this, "Show on screen", Prefs.K_SHOW, false) { on, _ ->
                if (on) startGoo() else stopGoo()
            }
            updaters.add {
                // reflect the real service state on the switch too
                val running = Prefs.show(prefs) && Settings.canDrawOverlays(this@SettingsActivity) && isGooServiceRunning()
                if (running != prefs.getBoolean(Prefs.K_SHOW, false)) {
                    prefs.edit().putBoolean(Prefs.K_SHOW, running).apply()
                }
            }
            divider(this)
            switchRow(this, "Pause when locked", Prefs.K_PAUSE_LOCKED, true)
        }

        section("GOO")
        val gooCard = LinearLayout(this)
        gooCard.orientation = LinearLayout.HORIZONTAL
        gooCard.gravity = Gravity.CENTER_VERTICAL
        gooCard.setPadding(dp(8), dp(12), dp(8), dp(12))
        gooCard.isClickable = true
        gooCard.contentDescription = "All goo settings"
        gooCard.setOnClickListener {
            settingsPage = false
            rebuild()
        }
        val mini = BlobView(this)
        mini.previewMode = true
        mini.applyPrefs(prefs)
        mini.edge = ""
        val mlp = LinearLayout.LayoutParams(dp(46), dp(46))
        gooCard.addView(mini, mlp)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        val clp = col.layoutParams as LinearLayout.LayoutParams
        clp.leftMargin = dp(12)
        val name = label("Goo", 16f, Color.WHITE)
        name.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        col.addView(name)
        col.addView(label("Floating friend for your screen", 12f, GREY))
        gooCard.addView(col)
        val all = label("All goo settings >", 12f, PINK)
        all.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        gooCard.addView(all)
        val gclp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        gooCard.layoutParams = gclp
        val holder = card { addView(gooCard) }
        updaters.add {
            // keep the mini blob in sync
            mini.applyPrefs(prefs)
            mini.edge = ""
            mini.invalidate()
            holder.invalidate()
        }
    }

    // ---------- overlay service control ----------

    private fun toggleGoo() {
        val running = Prefs.show(prefs) && Settings.canDrawOverlays(this) && isGooServiceRunning()
        if (running) stopGoo() else startGoo()
    }

    private fun startGoo() {
        if (!Settings.canDrawOverlays(this)) {
            pendingStart = true
            runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }.onFailure {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            }
            return
        }
        prefs.edit().putBoolean(Prefs.K_SHOW, true).apply()
        val i = Intent(this, GooService::class.java).setAction(GooService.ACTION_START)
        startForegroundService(i)
        refreshPreview()
        refreshUI()
    }

    private fun stopGoo() {
        prefs.edit().putBoolean(Prefs.K_SHOW, false).apply()
        stopService(Intent(this, GooService::class.java))
        refreshPreview()
        refreshUI()
    }
}
