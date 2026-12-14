package com.onehandplus.app

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import androidx.core.content.ContextCompat

class OneHandService : AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {

    private class Handle(val view: View, val lp: WindowManager.LayoutParams)

    private lateinit var wm: WindowManager
    private lateinit var prefs: SharedPreferences
    private lateinit var executor: ActionExecutor
    private val handler = Handler(Looper.getMainLooper())
    private val handles = mutableListOf<Handle>()

    private var previewView: TextView? = null
    private var previewParams: WindowManager.LayoutParams? = null

    private var currentPackage: String? = null
    private val appHistory = ArrayDeque<String>()
    private val activityCache = HashMap<String, Boolean>()
    private var homePackage: String? = null
    private var hiddenForApp = false

    private var displayManager: DisplayManager? = null
    private var receiverRegistered = false

    private val rebuildRunnable = Runnable { rebuildHandles() }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            scheduleRebuild(300)
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            handler.postDelayed({ applyVisibility() }, 200)
        }
    }

    // ---------------- lifecycle ----------------

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = Prefs.sp(this)
        executor = ActionExecutor(this)
        homePackage = resolveHomePackage()
        prefs.registerOnSharedPreferenceChangeListener(this)

        val dm = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        dm.registerDisplayListener(displayListener, handler)
        displayManager = dm

        val filter = IntentFilter()
        filter.addAction(Intent.ACTION_SCREEN_ON)
        filter.addAction(Intent.ACTION_SCREEN_OFF)
        filter.addAction(Intent.ACTION_USER_PRESENT)
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true

        rebuildHandles()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString() ?: return
        if (!isActivity(pkg, cls)) return
        if (pkg == currentPackage) return
        currentPackage = pkg

        if (pkg != packageName && pkg != homePackage && pkg != "com.android.systemui") {
            appHistory.remove(pkg)
            appHistory.addFirst(pkg)
            while (appHistory.size > 10) appHistory.removeLast()
        }

        if (::prefs.isInitialized) {
            val excluded = Prefs.excludedApps(prefs).contains(pkg)
            if (excluded != hiddenForApp) {
                hiddenForApp = excluded
                applyVisibility()
            }
        }
    }

    override fun onInterrupt() {}

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        scheduleRebuild(250)
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (key == Prefs.EXCLUDED_APPS) {
            val cur = currentPackage
            hiddenForApp = cur != null && Prefs.excludedApps(prefs).contains(cur)
        }
        scheduleRebuild(150)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        if (instance === this) instance = null
        handler.removeCallbacksAndMessages(null)
        if (::prefs.isInitialized) prefs.unregisterOnSharedPreferenceChangeListener(this)
        displayManager?.unregisterDisplayListener(displayListener)
        displayManager = null
        if (receiverRegistered) {
            try {
                unregisterReceiver(screenReceiver)
            } catch (e: Exception) {
                Log.w(TAG, "unregister failed", e)
            }
            receiverRegistered = false
        }
        removeHandles()
        val pv = previewView
        if (pv != null && ::wm.isInitialized) {
            try {
                wm.removeView(pv)
            } catch (e: Exception) {
                Log.w(TAG, "remove preview failed", e)
            }
        }
        previewView = null
        previewParams = null
    }

    // ---------------- public helpers ----------------

    /** ปิดบริการ: ลบแถบออกจากจอทันที แล้วให้ระบบปิด Accessibility ของแอปนี้ */
    fun turnOff() {
        cleanup()
        disableSelf()
    }

    fun isOnHomeOrSelf(): Boolean {
        val cur = currentPackage ?: return true
        return cur == homePackage || cur == packageName
    }

    fun forgetCurrentApp() {
        currentPackage?.let { appHistory.remove(it) }
    }

    fun clearAppHistory() {
        appHistory.clear()
    }

    /** หาปุ่ม "ล้างทั้งหมด" ในหน้าแอปล่าสุด (ดูจาก id / คำอธิบาย / ข้อความของปุ่ม) */
    fun findClearAllButton(): AccessibilityNodeInfo? {
        val roots = ArrayList<AccessibilityNodeInfo>()
        try {
            for (w in windows) {
                val r = w.root
                if (r != null) roots.add(r)
            }
        } catch (e: Exception) {
            Log.w(TAG, "windows failed", e)
        }
        rootInActiveWindow?.let { roots.add(it) }
        for (r in roots) {
            val found = searchClear(r, 0)
            if (found != null) return found
        }
        return null
    }

    private fun searchClear(n: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > 30) return null
        if (n.packageName?.toString() != packageName && n.isVisibleToUser && matchesClear(n)) return n
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            val f = searchClear(c, depth + 1)
            if (f != null) return f
        }
        return null
    }

    private fun matchesClear(n: AccessibilityNodeInfo): Boolean {
        val id = n.viewIdResourceName?.lowercase() ?: ""
        if (id.isNotEmpty() && !id.contains("search") && CLEAR_IDS.any { id.contains(it) }) return true
        val txt = ((n.contentDescription ?: "").toString() + " " + (n.text ?: "").toString()).lowercase()
        return CLEAR_WORDS.any { txt.contains(it) }
    }

    fun previousAppPackage(): String? = appHistory.firstOrNull { it != currentPackage }

    fun screenBounds(): Rect {
        return if (Build.VERSION.SDK_INT >= 30) {
            wm.currentWindowMetrics.bounds
        } else {
            legacyBounds()
        }
    }

    @Suppress("DEPRECATION")
    private fun legacyBounds(): Rect {
        val dm = DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(dm)
        return Rect(0, 0, dm.widthPixels, dm.heightPixels)
    }

    // ---------------- handles ----------------

    private fun scheduleRebuild(delayMs: Long) {
        handler.removeCallbacks(rebuildRunnable)
        handler.postDelayed(rebuildRunnable, delayMs)
    }

    /** จอนอกของ Magic V5 ~ 400dp, จอใน ~ 780dp -> ใช้ 600dp เป็นเส้นแบ่ง */
    private fun isCoverScreen(b: Rect): Boolean {
        val density = resources.configuration.densityDpi / 160f
        return minOf(b.width(), b.height()) / density < 600f
    }

    private fun rebuildHandles() {
        if (!::wm.isInitialized || !::prefs.isInitialized) return
        removeHandles()
        val b = screenBounds()
        val profile = Prefs.activeProfile(prefs, isCoverScreen(b))
        for (side in Side.values()) {
            if (prefs.getBoolean(Prefs.k(profile, Prefs.enabledKey(side)), true)) {
                addHandle(side, profile, b)
            }
        }
        applyVisibility()
    }

    private fun removeHandles() {
        if (!::wm.isInitialized) {
            handles.clear()
            return
        }
        for (h in handles) {
            try {
                wm.removeView(h.view)
            } catch (e: Exception) {
                Log.w(TAG, "remove handle failed", e)
            }
        }
        handles.clear()
    }

    private fun addHandle(side: Side, profile: String, b: Rect) {
        val isRight = side == Side.RIGHT
        val screenW = b.width()
        val screenH = b.height()

        val widthPx = dp(prefs.getInt(Prefs.k(profile, Prefs.widthKey(side)), Prefs.DEF_WIDTH))
        val heightPct = prefs.getInt(Prefs.k(profile, Prefs.heightKey(side)), Prefs.DEF_HEIGHT)
        val heightPx = (screenH * heightPct / 100f).toInt().coerceAtLeast(dp(40))
        val posPct = prefs.getInt(Prefs.k(profile, Prefs.posKey(side)), Prefs.DEF_POS)
        val centerY = screenH * posPct / 100f
        val topY = (centerY - heightPx / 2f).toInt().coerceIn(0, (screenH - heightPx).coerceAtLeast(0))
        val color = Prefs.parseColor(prefs.getString(Prefs.k(profile, Prefs.colorKey(side)), Prefs.DEF_COLOR))
        val alphaPct = prefs.getInt(Prefs.k(profile, Prefs.alphaKey(side)), Prefs.DEF_ALPHA)

        val view = View(this)
        val r = widthPx.toFloat()
        val bg = GradientDrawable()
        bg.setColor(Color.argb(alphaPct * 255 / 100, Color.red(color), Color.green(color), Color.blue(color)))
        bg.cornerRadii = if (isRight) {
            floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
        } else {
            floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
        }
        view.background = bg

        val lp = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or (if (isRight) Gravity.END else Gravity.START)
        lp.x = 0
        lp.y = topY
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES

        val detector = EdgeGestureDetector(this, isRight, screenW, prefs, object : EdgeGestureDetector.Callback {
            override fun onPreview(gesture: Gesture?, rawX: Float, rawY: Float) {
                showPreview(side, profile, gesture, rawX, rawY)
            }

            override fun onGesture(gesture: Gesture) {
                hidePreview()
                trigger(side, profile, gesture)
            }

            override fun onCancel() {
                hidePreview()
            }

            override fun onEnterLongZone() {
                vibrate(true)
            }
        })
        view.setOnTouchListener(detector)

        try {
            wm.addView(view, lp)
            handles.add(Handle(view, lp))
        } catch (e: Exception) {
            Log.e(TAG, "addView failed", e)
        }
    }

    private fun applyVisibility() {
        if (!::wm.isInitialized || !::prefs.isInitialized) return
        val b = screenBounds()
        val landscape = b.width() > b.height()
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        val locked = km.isKeyguardLocked && prefs.getBoolean(Prefs.HIDE_ON_LOCKSCREEN, true)
        val hide = hiddenForApp || locked || (landscape && prefs.getBoolean(Prefs.HIDE_LANDSCAPE, false))
        val notTouch = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        for (h in handles) {
            val newFlags = if (hide) h.lp.flags or notTouch else h.lp.flags and notTouch.inv()
            h.view.visibility = if (hide) View.INVISIBLE else View.VISIBLE
            if (newFlags != h.lp.flags) {
                h.lp.flags = newFlags
                try {
                    wm.updateViewLayout(h.view, h.lp)
                } catch (e: Exception) {
                    Log.w(TAG, "update handle failed", e)
                }
            }
        }
    }

    private fun trigger(side: Side, profile: String, g: Gesture) {
        val action = Prefs.actionFor(prefs, profile, side, g)
        if (action == ActionType.NONE.id) return
        vibrate(false)
        handler.postDelayed({ executor.execute(action) }, 30)
    }

    // ---------------- preview bubble ----------------

    private fun ensurePreview(): TextView? {
        val existing = previewView
        if (existing != null) return existing
        val tv = TextView(this)
        tv.setTextColor(Color.WHITE)
        tv.textSize = 15f
        tv.setPadding(dp(14), dp(8), dp(14), dp(8))
        val bg = GradientDrawable()
        bg.setColor(Color.argb(225, 33, 33, 33))
        bg.cornerRadius = dp(18).toFloat()
        tv.background = bg
        tv.visibility = View.GONE

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        return try {
            wm.addView(tv, lp)
            previewView = tv
            previewParams = lp
            tv
        } catch (e: Exception) {
            Log.w(TAG, "add preview failed", e)
            null
        }
    }

    private fun showPreview(side: Side, profile: String, g: Gesture?, x: Float, y: Float) {
        if (!prefs.getBoolean(Prefs.SHOW_PREVIEW, true)) return
        if (g == null) {
            hidePreview()
            return
        }
        val tv = ensurePreview() ?: return
        val lp = previewParams ?: return
        tv.text = arrow(side, g) + "  " + Actions.label(this, Prefs.actionFor(prefs, profile, side, g))
        tv.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val w = tv.measuredWidth
        val b = screenBounds()
        val rawPos = if (side == Side.LEFT) x.toInt() + dp(28) else x.toInt() - dp(28) - w
        lp.x = rawPos.coerceIn(0, (b.width() - w).coerceAtLeast(0))
        lp.y = (y.toInt() - dp(72)).coerceAtLeast(0)
        tv.visibility = View.VISIBLE
        try {
            wm.updateViewLayout(tv, lp)
        } catch (e: Exception) {
            Log.w(TAG, "update preview failed", e)
        }
    }

    private fun hidePreview() {
        previewView?.visibility = View.GONE
    }

    private fun arrow(side: Side, g: Gesture): String {
        val toRight = side == Side.LEFT
        val base = when (g) {
            Gesture.STRAIGHT_SHORT, Gesture.STRAIGHT_LONG -> if (toRight) "→" else "←"
            Gesture.UP_SHORT, Gesture.UP_LONG -> if (toRight) "↗" else "↖"
            Gesture.DOWN_SHORT, Gesture.DOWN_LONG -> if (toRight) "↘" else "↙"
        }
        return if (g.isLong) base + base else base
    }

    // ---------------- misc ----------------

    private fun vibrate(light: Boolean) {
        if (!prefs.getBoolean(Prefs.VIBRATE, true)) return
        val ms = if (light) 8L else prefs.getInt(Prefs.VIBRATE_MS, Prefs.DEF_VIBRATE_MS).toLong()
        try {
            getVibrator().vibrate(VibrationEffect.createOneShot(ms.coerceAtLeast(1L), VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) {
            Log.w(TAG, "vibrate failed", e)
        }
    }

    @Suppress("DEPRECATION")
    private fun getVibrator(): Vibrator {
        return if (Build.VERSION.SDK_INT >= 31) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }

    private fun isActivity(pkg: String, cls: String): Boolean {
        val key = "$pkg/$cls"
        val cached = activityCache[key]
        if (cached != null) return cached
        val result = try {
            packageManager.getActivityInfo(ComponentName(pkg, cls), 0)
            true
        } catch (e: Exception) {
            false
        }
        if (activityCache.size > 500) activityCache.clear()
        activityCache[key] = result
        return result
    }

    @Suppress("DEPRECATION")
    private fun resolveHomePackage(): String? {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val TAG = "OneHandService"

        private val CLEAR_IDS = listOf(
            "clear_all", "clearall", "clear_recent", "recents_clear", "clean", "delete_all",
            "remove_all", "btn_clear", "clear"
        )
        private val CLEAR_WORDS = listOf(
            "clear all", "close all", "remove all", "dismiss all",
            "ล้างทั้งหมด", "ปิดทั้งหมด", "ลบทั้งหมด", "ล้าง",
            "清除", "全部清除", "一键清理"
        )

        @Volatile
        var instance: OneHandService? = null
            private set
    }
}
