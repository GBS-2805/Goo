package com.goo.app

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import kotlin.math.max
import kotlin.math.min

class GooService : Service(), BlobView.Listener, SharedPreferences.OnSharedPreferenceChangeListener {

    companion object {
        const val ACTION_START = "com.goo.app.action.START"
        const val ACTION_HIDE = "com.goo.app.action.HIDE"
        const val CHANNEL_ID = "goo_floating"
        const val NOTIF_ID = 7301
        const val IDLE_MS = 18000L
    }

    private lateinit var wm: WindowManager
    private lateinit var prefs: SharedPreferences
    private var blob: BlobView? = null
    private var blobLp: WindowManager.LayoutParams? = null
    private var note: NoteCard? = null

    var screenW = 0
    var screenH = 0
    private var density = 1f
    private var sizePx = 0
    private var topInset = 0
    private var bottomInset = 0

    private var centerX = 0f
    private var centerY = 0f
    private var edge = "right"
    private var frac = 0.5f

    private var dragStartCx = 0f
    private var dragStartCy = 0f
    private var dragging = false
    private var snapping: ValueAnimator? = null

    private var hiddenForLock = false
    private var lastInteraction = 0L
    private var startedForeground = false

    private val handler = Handler(Looper.getMainLooper())
    private var blinkRunnable: Runnable? = null
    private var idleRunnable: Runnable? = null
    private val lookReset = Runnable {
        if (!dragging) blob?.clearLook()
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (!Prefs.pauseLocked(prefs)) return
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> hideForLock()
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                    if (!km.isKeyguardLocked) restoreFromLock()
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = Prefs.sp(this)
        density = resources.displayMetrics.density
        note = NoteCard(this, wm, prefs).also { n ->
            n.onClosed = {
                lastInteraction = SystemClock.uptimeMillis()
                blob?.clearLook()
                blob?.wake()
            }
            n.onTouchAt = { x, y ->
                lastInteraction = SystemClock.uptimeMillis()
                blob?.wake()
                if (Prefs.follow(prefs)) {
                    blob?.let { b ->
                        val lp = blobLp
                        if (lp != null) {
                            b.lookAtPoint(x - lp.x, y - lp.y)
                            handler.removeCallbacks(lookReset)
                            handler.postDelayed(lookReset, 1600L)
                        }
                    }
                }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(this)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screenReceiver, filter)
        scheduleBlink()
        scheduleIdle()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_HIDE) {
            prefs.edit().putBoolean(Prefs.K_SHOW, false).apply()
            teardownViews()
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundCompat()
        if (Prefs.show(prefs)) {
            if (blob == null) showBlob()
        } else {
            blob?.let { runCatching { wm.removeView(it) } }
            blob = null
        }
        return START_STICKY
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "Goo floating friend", NotificationManager.IMPORTANCE_LOW)
            ch.description = "Keeps Goo floating over other apps"
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val hide = PendingIntent.getService(
            this, 2, Intent(this, GooService::class.java).setAction(ACTION_HIDE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ID) else @Suppress("DEPRECATION") Notification.Builder(this)
        val n = builder
            .setSmallIcon(R.drawable.ic_goo)
            .setContentTitle("Goo")
            .setContentText("Goo is floating over your apps")
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, "Hide", hide)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
        startedForeground = true
    }

    private fun refreshScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val m = wm.currentWindowMetrics
            val b = m.bounds
            screenW = b.width(); screenH = b.height()
            val ins = m.windowInsets
            topInset = ins.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
            bottomInset = ins.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
        } else {
            val dm = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            screenW = dm.widthPixels; screenH = dm.heightPixels
            topInset = systemDimen("status_bar_height")
            bottomInset = systemDimen("navigation_bar_height")
        }
    }

    private fun systemDimen(name: String): Int {
        val id = resources.getIdentifier(name, "dimen", "android")
        return if (id > 0) runCatching { resources.getDimensionPixelSize(id) }.getOrDefault(0) else 0
    }

    private fun showBlob() {
        refreshScreen()
        sizePx = dp(Prefs.sizeDp(prefs).toFloat())
        val mode = Prefs.edgeMode(prefs)
        edge = if (mode == "auto") Prefs.blobEdge(prefs) else mode
        frac = Prefs.blobPos(prefs).coerceIn(0.08f, 0.92f)
        computeRestCenter()

        val b = BlobView(this)
        b.applyPrefs(prefs)
        b.edge = edge
        b.listener = this
        val lp = WindowManager.LayoutParams(
            sizePx, sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) lp.fitInsetsTypes = 0
        blob = b
        blobLp = lp
        positionBlob()
        runCatching { wm.addView(b, lp) }.onFailure { blob = null; blobLp = null; return }
        positionBlob()
        lastInteraction = SystemClock.uptimeMillis()
        if (hiddenForLock) b.visibility = android.view.View.GONE
    }

    private fun restTarget(e: String, f: Float): Pair<Float, Float> {
        val margin = sizePx * 0.42f
        val minY = topInset + margin
        val maxY = (screenH - bottomInset - margin).coerceAtLeast(minY)
        val minX = margin
        val maxX = (screenW - margin).coerceAtLeast(minX)
        return when (e) {
            "left" -> 0f to (f * screenH).coerceIn(minY, maxY)
            "right" -> screenW.toFloat() to (f * screenH).coerceIn(minY, maxY)
            "top" -> (f * screenW).coerceIn(minX, maxX) to topInset.toFloat()
            else -> (f * screenW).coerceIn(minX, maxX) to (screenH - bottomInset).toFloat()
        }
    }

    private fun computeRestCenter() {
        val t = restTarget(edge, frac)
        centerX = t.first
        centerY = t.second
    }

    private fun updateBlobPos() {
        val b = blob ?: return
        val lp = blobLp ?: return
        positionBlob()
        runCatching { wm.updateViewLayout(b, lp) }
    }

    /**
     * Keeps the window fully on screen and draws the blob at its real screen center inside it.
     * When the center sits on a screen edge, the outer half of the blob is clipped, which makes
     * the semicircle tab tucked into the edge.
     */
    private fun positionBlob() {
        val b = blob ?: return
        val lp = blobLp ?: return
        val maxX = (screenW - sizePx).coerceAtLeast(0)
        val maxY = (screenH - sizePx).coerceAtLeast(0)
        lp.x = (centerX - sizePx / 2f).toInt().coerceIn(0, maxX)
        lp.y = (centerY - sizePx / 2f).toInt().coerceIn(0, maxY)
        b.setDrawCenter(centerX - lp.x, centerY - lp.y)
        b.setClipRect(
            -lp.x.toFloat(),
            (topInset - lp.y).toFloat(),
            (screenW - lp.x).toFloat(),
            (screenH - bottomInset - lp.y).toFloat()
        )
    }

    private fun applyPrefsToBlob() {
        val b = blob ?: return
        b.applyPrefs(prefs)
    }

    // ---- Blob interactions ----

    override fun onBlobTap() {
        wakeUp()
        haptic()
        val n = note ?: return
        if (n.isOpen) {
            n.requestClose()
        } else {
            n.show(centerX, centerY)
        }
    }

    override fun onBlobDrag(dx: Float, dy: Float, rawX: Float, rawY: Float) {
        wakeUp()
        snapping?.cancel()
        if (!dragging) {
            dragging = true
            dragStartCx = centerX
            dragStartCy = centerY
        }
        // move the blob with the finger, keep its center on screen
        centerX = (centerX + dx).coerceIn(0f, screenW.toFloat())
        centerY = (centerY + dy).coerceIn(0f, screenH.toFloat())
        updateBlobPos()
        blob?.let { b ->
            b.setDrag(centerX - dragStartCx, centerY - dragStartCy)
            if (Prefs.follow(prefs)) {
                blobLp?.let { b.lookAtPoint(rawX - it.x, rawY - it.y) }
                handler.removeCallbacks(lookReset)
            }
            if (dx != 0f || dy != 0f) b.clearLookIfNotFollow(prefs)
        }
    }

    private fun BlobView.clearLookIfNotFollow(p: SharedPreferences) {
        if (!Prefs.follow(p)) clearLook()
    }

    override fun onBlobDragEnd() {
        if (!dragging) return
        dragging = false
        lastInteraction = SystemClock.uptimeMillis()
        haptic()
        val mode = Prefs.edgeMode(prefs)
        val newEdge: String
        val newFrac: Float
        if (mode == "left" || mode == "right") {
            newEdge = mode
            newFrac = (centerY / screenH).coerceIn(0.08f, 0.92f)
        } else {
            val dl = centerX
            val dr = screenW - centerX
            val dt = centerY - topInset
            val db = (screenH - bottomInset) - centerY
            val m = min(min(dl, dr), min(dt, db))
            newEdge = when (m) {
                dl -> "left"
                dr -> "right"
                dt -> "top"
                else -> "bottom"
            }
            newFrac = if (newEdge == "left" || newEdge == "right") {
                (centerY / screenH).coerceIn(0.08f, 0.92f)
            } else {
                (centerX / screenW).coerceIn(0.08f, 0.92f)
            }
        }
        edge = newEdge
        frac = newFrac
        val target = restTarget(newEdge, newFrac)
        val tx = target.first
        val ty = target.second
        val b = blob ?: return
        b.edge = newEdge
        b.setResting(true)
        prefs.edit().putString(Prefs.K_BLOB_EDGE, newEdge).putFloat(Prefs.K_BLOB_POS, frac).apply()
        val sx = centerX; val sy = centerY
        val give = Prefs.give(prefs) / 100f
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = (400 - give * 160).toLong().coerceAtLeast(220)
        anim.interpolator = OvershootInterpolator(0.25f + give * 0.55f)
        anim.addUpdateListener {
            val t = it.animatedValue as Float
            centerX = sx + (tx - sx) * t
            centerY = sy + (ty - sy) * t
            updateBlobPos()
        }
        anim.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                centerX = tx; centerY = ty
                updateBlobPos()
                // keep the tuck exact
                snapping = null
            }
        })
        snapping = anim
        anim.start()
    }

    private fun snapToEdgeMode(mode: String, animate: Boolean) {
        if (blob == null) return
        if (mode == "auto") return
        val newEdge = if (mode == "left") "left" else "right"
        val newFrac = if (edge == newEdge) frac else (centerY / screenH).coerceIn(0.08f, 0.92f)
        edge = newEdge; frac = newFrac
        val target = restTarget(newEdge, newFrac)
        val tx = target.first
        val ty = target.second
        prefs.edit().putString(Prefs.K_BLOB_EDGE, newEdge).putFloat(Prefs.K_BLOB_POS, frac).apply()
        val b = blob ?: return
        b.edge = newEdge
        if (!animate) {
            centerX = tx; centerY = ty; updateBlobPos(); return
        }
        b.setResting(true)
        val sx = centerX; val sy = centerY
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = 360
        anim.interpolator = OvershootInterpolator(0.5f)
        anim.addUpdateListener {
            val t = it.animatedValue as Float
            centerX = sx + (tx - sx) * t
            centerY = sy + (ty - sy) * t
            updateBlobPos()
        }
        snapping?.cancel()
        snapping = anim
        anim.start()
    }

    private fun haptic() {
        if (!Prefs.haptics(prefs)) return
        blob?.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    }

    private fun wakeUp() {
        lastInteraction = SystemClock.uptimeMillis()
        blob?.wake()
    }

    // ---- Timers ----

    private fun scheduleBlink() {
        blinkRunnable?.let { handler.removeCallbacks(it) }
        val r = object : Runnable {
            override fun run() {
                val b = blob
                if (b != null && b.visibility == android.view.View.VISIBLE && !dragging) b.blinkOnce()
                val delay = max(500L, Prefs.blink(prefs) * 1000L)
                handler.postDelayed(this, delay)
            }
        }
        blinkRunnable = r
        handler.postDelayed(r, max(500L, Prefs.blink(prefs) * 1000L))
    }

    private fun scheduleIdle() {
        idleRunnable?.let { handler.removeCallbacks(it) }
        val r = object : Runnable {
            override fun run() {
                val b = blob
                val n = note
                if (Prefs.sleep(prefs) && b != null && b.visibility == android.view.View.VISIBLE &&
                    !dragging && n?.isOpen != true &&
                    SystemClock.uptimeMillis() - lastInteraction > IDLE_MS && !b.isSleeping()) {
                    b.setSleeping(true)
                }
                handler.postDelayed(this, 1000L)
            }
        }
        idleRunnable = r
        handler.postDelayed(r, 1000L)
    }

    // ---- Lock handling ----

    private fun hideForLock() {
        if (hiddenForLock) return
        hiddenForLock = true
        note?.dismissNow()
        blob?.visibility = android.view.View.GONE
    }

    private fun restoreFromLock() {
        if (!hiddenForLock) return
        hiddenForLock = false
        blob?.visibility = android.view.View.VISIBLE
        wakeUp()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val oldW = screenW; val oldH = screenH
        refreshScreen()
        if (oldW != screenW || oldH != screenH) {
            note?.dismissNow()
            refreshScreen()
            computeRestCenter()
            updateBlobPos()
        }
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        when (key) {
            Prefs.K_RAMP, Prefs.K_EYES, Prefs.K_EYES_STYLE, Prefs.K_GRAIN, Prefs.K_STRETCH, Prefs.K_GIVE, Prefs.K_SQUINT -> applyPrefsToBlob()
            Prefs.K_BLINK -> scheduleBlink()
            Prefs.K_SIZE -> {
                val b = blob ?: return
                val newSize = dp(Prefs.sizeDp(sp!!).toFloat())
                if (newSize != sizePx) {
                    sizePx = newSize
                    blobLp?.let { it.width = sizePx; it.height = sizePx }
                    computeRestCenter()
                    updateBlobPos()
                }
            }
            Prefs.K_EDGE_MODE -> {
                val mode = Prefs.edgeMode(sp!!)
                if (mode != "auto") snapToEdgeMode(mode, true)
            }
            Prefs.K_SHOW -> {
                if (sp != null && !Prefs.show(sp)) {
                    teardownViews()
                    stopSelf()
                }
            }
        }
    }

    private fun teardownViews() {
        note?.dismissNow()
        blob?.let { runCatching { wm.removeView(it) } }
        blob = null
        blobLp = null
        snapping?.cancel()
        snapping = null
    }

    private fun dp(v: Float): Int = (v * density + 0.5f).toInt()

    override fun onDestroy() {
        teardownViews()
        handler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(screenReceiver) }
        runCatching { prefs.unregisterOnSharedPreferenceChangeListener(this) }
        if (startedForeground) runCatching { stopForeground(true) }
        super.onDestroy()
    }
}
