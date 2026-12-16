package com.vigo.themeinstaller

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class IslandService : NotificationListenerService() {

    companion object {
        var instance: IslandService? = null
            private set
        const val PREFS = "island"
        const val KEY_ENABLED = "enabled"
        const val KEY_IDLE = "idle"
        const val KEY_CHARGE = "charge"
        private const val SHOW_MS = 5000L
    }

    private data class Content(
        val mode: IslandView.Mode,
        val icon: Drawable? = null,
        val label: CharSequence = "",
        val title: CharSequence = "",
        val body: CharSequence = "",
        val level: Int = 0,
        val intent: PendingIntent? = null,
        val key: String? = null,
        val autoCancel: Boolean = false,
    )

    private val main = Handler(Looper.getMainLooper())
    private var wm: WindowManager? = null
    private var windowCtx: Context? = null
    private var view: IslandView? = null
    private var params: WindowManager.LayoutParams? = null
    private var expandedNow = false
    private var current: Content? = null
    private val collapseRunnable = Runnable { collapse() }
    private var lastKey: String? = null
    private var lastText: String? = null
    private var lastTime = 0L

    private var screenW = 1080
    private var holeCx = 540f
    private var holeCy = 40f
    private var holeR = 15f
    private val d get() = resources.displayMetrics.density

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_POWER_CONNECTED && prefs().getBoolean(KEY_CHARGE, true)) {
                main.postDelayed({ show(Content(IslandView.Mode.CHARGING, level = batteryLevel())) }, 400)
            }
        }
    }

    private fun prefs() = getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ------------------------------------------------------------ lifecycle

    override fun onListenerConnected() {
        instance = this
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(powerReceiver, IntentFilter(Intent.ACTION_POWER_CONNECTED), Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(powerReceiver, IntentFilter(Intent.ACTION_POWER_CONNECTED))
        }
        refresh()
    }

    override fun onListenerDisconnected() {
        runCatching { unregisterReceiver(powerReceiver) }
        removeOverlay()
        if (instance === this) instance = null
    }

    override fun onDestroy() {
        removeOverlay()
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val landscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        view?.visibility = if (landscape) android.view.View.GONE else android.view.View.VISIBLE
    }

    /** Re-reads settings; adds or removes the overlay. Safe to call any time. */
    fun refresh() {
        main.post {
            val enabled = prefs().getBoolean(KEY_ENABLED, true)
            if (!enabled || !Settings.canDrawOverlays(this)) {
                removeOverlay(); return@post
            }
            if (view == null) addOverlay()
            view?.showIdle = prefs().getBoolean(KEY_IDLE, true)
            view?.invalidate()
        }
    }

    fun showTest() {
        main.post {
            show(
                Content(
                    IslandView.Mode.NOTIFICATION,
                    icon = runCatching { packageManager.getApplicationIcon(packageName) }.getOrNull(),
                    label = "VIGO Theme",
                    title = "Dynamic Island đã sẵn sàng",
                    body = "Thông báo mới sẽ hiện ở đây, quanh camera của Xiaomi 13."
                )
            )
        }
    }

    fun isOverlayActive() = view != null

    // ------------------------------------------------------------ notifications

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (view == null) return
        val n = sbn.notification ?: return
        if (sbn.packageName == packageName) return
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val ranking = Ranking()
        if (currentRanking?.getRanking(sbn.key, ranking) == true &&
            ranking.importance < NotificationManager.IMPORTANCE_DEFAULT
        ) return

        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE) ?: ""
        val body = extras.getCharSequence(Notification.EXTRA_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ""
        if (title.isBlank() && body.isBlank()) return

        // Ignore silent updates of the same notification.
        val text = "$title|$body"
        val now = System.currentTimeMillis()
        if (sbn.key == lastKey && text == lastText && now - lastTime < 3000) return
        lastKey = sbn.key; lastText = text; lastTime = now

        val pm = packageManager
        val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)) }.getOrDefault(sbn.packageName)
        val icon: Drawable? = runCatching { n.getLargeIcon()?.loadDrawable(this) }.getOrNull()
            ?: runCatching { pm.getApplicationIcon(sbn.packageName) }.getOrNull()

        main.post {
            show(
                Content(
                    IslandView.Mode.NOTIFICATION, icon, label, title, body,
                    intent = n.contentIntent, key = sbn.key,
                    autoCancel = n.flags and Notification.FLAG_AUTO_CANCEL != 0
                )
            )
        }
    }

    // ------------------------------------------------------------ overlay

    private fun dp(v: Float) = v * d

    private fun measureHole() {
        val dm = getSystemService(DisplayManager::class.java)
        val display = dm.getDisplay(Display.DEFAULT_DISPLAY)
        val wctx = createDisplayContext(display)
            .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        val w = wctx.getSystemService(WindowManager::class.java)
        wm = w
        windowCtx = wctx
        val metrics = w.maximumWindowMetrics
        screenW = metrics.bounds.width()
        val screenH = metrics.bounds.height()
        val rect = metrics.windowInsets.displayCutout?.boundingRects?.firstOrNull {
            it.top < screenH / 5 && it.centerX() in (screenW / 3)..(screenW * 2 / 3)
        }
        if (rect != null && rect.width() > 0) {
            holeCx = rect.exactCenterX()
            holeCy = rect.exactCenterY()
            holeR = min(rect.width(), rect.height()) / 2f
        } else {
            // Fallback for a centered punch-hole like the Xiaomi 13.
            holeCx = screenW / 2f; holeCy = dp(15f); holeR = dp(6f)
        }
    }

    private fun collapsedRect(): RectF {
        val h = max(holeR * 2 + dp(12f), dp(30f))
        val w = h * 3.4f
        val top = max(0f, holeCy - h / 2)
        return RectF(holeCx - w / 2, top, holeCx + w / 2, top + h)
    }

    private fun expandedRect(mode: IslandView.Mode): RectF {
        val c = collapsedRect()
        return if (mode == IslandView.Mode.NOTIFICATION) {
            val margin = dp(10f)
            RectF(margin, c.top, screenW - margin, c.bottom + dp(48f))
        } else {
            val w = min(screenW - dp(40f), c.width() * 2.6f)
            RectF(holeCx - w / 2, c.top, holeCx + w / 2, c.bottom)
        }
    }

    private fun addOverlay() {
        measureHole()
        val w = wm ?: return
        val v = IslandView(windowCtx ?: return)
        val c = collapsedRect()
        v.collapsed = c; v.expanded = expandedRect(IslandView.Mode.NOTIFICATION)
        v.holeCx = holeCx; v.holeCy = holeCy; v.holeR = holeR
        v.showIdle = prefs().getBoolean(KEY_IDLE, true)

        val p = WindowManager.LayoutParams(
            c.width().toInt(), c.height().toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            setFitInsetsTypes(0)
            title = "VIGO Island"
        }
        params = p
        view = v
        placeWindow(c)
        setupTouch(v)
        runCatching { w.addView(v, p) }.onFailure { view = null; params = null }
    }

    private fun removeOverlay() {
        main.removeCallbacks(collapseRunnable)
        view?.let { v -> runCatching { wm?.removeViewImmediate(v) } }
        view = null; params = null; expandedNow = false
    }

    /** Moves/resizes the window to [r]; the view draws relative to the window origin. */
    private fun placeWindow(r: RectF) {
        val p = params ?: return
        val v = view ?: return
        p.x = r.left.toInt(); p.y = r.top.toInt()
        p.width = r.width().toInt() + 1; p.height = r.height().toInt() + 1
        v.originX = p.x.toFloat(); v.originY = p.y.toFloat()
        if (v.isAttachedToWindow) runCatching { wm?.updateViewLayout(v, p) }
        v.invalidate()
    }

    private fun show(content: Content) {
        val v = view ?: return
        current = content
        v.mode = content.mode
        v.icon = content.icon
        v.appLabel = content.label
        v.title = content.title
        v.body = content.body
        v.chargeLevel = content.level
        val target = expandedRect(content.mode)
        val old = v.expanded
        v.expanded = target
        // Window covers both shapes during the change, then shrinks to the target.
        val union = RectF(v.collapsed).apply { union(target); if (expandedNow) union(old) }
        placeWindow(union)
        if (expandedNow) {
            v.snapTo(0.9f)
        }
        v.animateTo(1f, 520, OvershootInterpolator(1.15f)) { placeWindow(target) }
        expandedNow = true
        main.removeCallbacks(collapseRunnable)
        main.postDelayed(collapseRunnable, if (content.mode == IslandView.Mode.CHARGING) 3000 else SHOW_MS)
    }

    private fun collapse() {
        val v = view ?: return
        if (!expandedNow) return
        main.removeCallbacks(collapseRunnable)
        expandedNow = false
        v.animateTo(0f, 380, DecelerateInterpolator(1.6f)) {
            placeWindow(v.collapsed)
            current = null
        }
    }

    private fun setupTouch(v: IslandView) {
        var downY = 0f
        var downX = 0f
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; true }
                MotionEvent.ACTION_UP -> {
                    val dy = e.rawY - downY
                    val dx = e.rawX - downX
                    if (!expandedNow) {
                        current = null
                    } else if (dy < -dp(16f)) {
                        collapse()
                    } else if (abs(dy) < dp(12f) && abs(dx) < dp(12f)) {
                        openCurrent()
                    }
                    true
                }
                else -> true
            }
        }
    }

    private fun openCurrent() {
        val c = current
        c?.intent?.let { pi ->
            runCatching {
                val opts = if (Build.VERSION.SDK_INT >= 34) {
                    ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                        .toBundle()
                } else null
                pi.send(this, 0, null, null, null, null, opts)
            }
            if (c.autoCancel && c.key != null) runCatching { cancelNotification(c.key) }
        }
        collapse()
    }

    private fun batteryLevel(): Int =
        getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0
}
