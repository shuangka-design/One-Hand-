package com.onehandplus.app

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * จับท่าปัดจากแถบขอบจอ: ตรง / เฉียงขึ้น / เฉียงลง x สั้น / ยาว
 * ปัดยาวแยกได้ 2 แบบ: ตามระยะ (distance) หรือ ปัดแล้วค้างนิ้ว (hold)
 */
class EdgeGestureDetector(
    context: Context,
    private val isRight: Boolean,
    private val screenWidth: Int,
    private val prefs: SharedPreferences,
    private val cb: Callback
) : View.OnTouchListener {

    interface Callback {
        fun onPreview(gesture: Gesture?, rawX: Float, rawY: Float)
        fun onGesture(gesture: Gesture)
        fun onCancel()
        fun onEnterLongZone()
    }

    private val density = context.resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())

    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var anchorX = 0f
    private var anchorY = 0f
    private var tracking = false
    private var consumed = false
    private var inLongZone = false

    private val holdRunnable = Runnable {
        if (tracking && !consumed && isHoldMode()) {
            val g = classify(lastX, lastY, true)
            if (g != null) {
                consumed = true
                cb.onGesture(g)
            }
        }
    }

    private fun isHoldMode(): Boolean =
        prefs.getString(Prefs.LONG_MODE, Prefs.LONG_MODE_DISTANCE) == Prefs.LONG_MODE_HOLD

    private fun minDist(): Float = prefs.getInt(Prefs.MIN_DISTANCE, Prefs.DEF_MIN_DISTANCE) * density
    private fun longDist(): Float = screenWidth * prefs.getInt(Prefs.LONG_DISTANCE, Prefs.DEF_LONG_DISTANCE) / 100f
    private fun holdMs(): Long = prefs.getInt(Prefs.HOLD_MS, Prefs.DEF_HOLD_MS).toLong()

    private fun inward(x: Float): Float = if (isRight) startX - x else x - startX

    override fun onTouch(v: View, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = e.rawX
                startY = e.rawY
                lastX = startX
                lastY = startY
                anchorX = startX
                anchorY = startY
                tracking = true
                consumed = false
                inLongZone = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracking || consumed) return true
                lastX = e.rawX
                lastY = e.rawY
                if (isHoldMode()) {
                    val moved = hypot(lastX - anchorX, lastY - anchorY)
                    if (moved > 12f * density) {
                        anchorX = lastX
                        anchorY = lastY
                        handler.removeCallbacks(holdRunnable)
                        if (classify(lastX, lastY, false) != null) {
                            handler.postDelayed(holdRunnable, holdMs())
                        }
                    }
                } else {
                    val dist = hypot(inward(lastX), lastY - startY)
                    val isLong = inward(lastX) > 0f && dist >= longDist()
                    if (isLong && !inLongZone) {
                        inLongZone = true
                        cb.onEnterLongZone()
                    } else if (!isLong) {
                        inLongZone = false
                    }
                }
                cb.onPreview(classify(lastX, lastY, false), lastX, lastY)
            }
            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(holdRunnable)
                if (tracking && !consumed) {
                    val g = classify(e.rawX, e.rawY, false)
                    if (g != null) cb.onGesture(g) else cb.onCancel()
                } else {
                    cb.onCancel()
                }
                tracking = false
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_OUTSIDE -> {
                handler.removeCallbacks(holdRunnable)
                tracking = false
                cb.onCancel()
            }
        }
        return true
    }

    private fun classify(x: Float, y: Float, forceLong: Boolean): Gesture? {
        val dx = inward(x)
        val dy = y - startY
        val dist = hypot(dx, dy)
        if (dx <= 0f || dist < minDist()) return null
        val angle = Math.toDegrees(atan2((-dy).toDouble(), dx.toDouble()))
        val isLong = forceLong || (!isHoldMode() && dist >= longDist())
        return when {
            angle > DIAGONAL -> if (isLong) Gesture.UP_LONG else Gesture.UP_SHORT
            angle < -DIAGONAL -> if (isLong) Gesture.DOWN_LONG else Gesture.DOWN_SHORT
            else -> if (isLong) Gesture.STRAIGHT_LONG else Gesture.STRAIGHT_SHORT
        }
    }

    companion object {
        private const val DIAGONAL = 30.0
    }
}
