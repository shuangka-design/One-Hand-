package com.onehandplus.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Path
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import android.view.KeyEvent
import android.widget.Toast

class ActionExecutor(private val service: OneHandService) {

    private val handler = Handler(Looper.getMainLooper())
    private val audio = service.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val camera = service.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private var torchId: String? = null
    private var torchOn = false

    init {
        try {
            val ids = camera.cameraIdList
            torchId = ids.firstOrNull { id ->
                val ch = camera.getCameraCharacteristics(id)
                ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: ids.firstOrNull { id ->
                camera.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            camera.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    if (cameraId == torchId) torchOn = enabled
                }
            }, handler)
        } catch (e: Exception) {
            Log.w(TAG, "torch init failed", e)
        }
    }

    fun execute(action: String) {
        try {
            executeInternal(action)
        } catch (e: Exception) {
            Log.e(TAG, "action failed: $action", e)
            toast("ทำคำสั่งไม่สำเร็จ")
        }
    }

    private fun executeInternal(action: String) {
        if (action.startsWith(Actions.APP_PREFIX)) {
            launchApp(action.removePrefix(Actions.APP_PREFIX), false)
            return
        }
        val type = ActionType.fromId(action) ?: return
        if (Build.VERSION.SDK_INT < type.minSdk) {
            toast("Android เวอร์ชันนี้ไม่รองรับคำสั่งนี้")
            return
        }
        when (type) {
            ActionType.NONE -> Unit
            ActionType.DISABLE_SERVICE -> disableService()
            ActionType.BACK -> global(AccessibilityService.GLOBAL_ACTION_BACK)
            ActionType.HOME -> global(AccessibilityService.GLOBAL_ACTION_HOME)
            ActionType.RECENTS -> global(AccessibilityService.GLOBAL_ACTION_RECENTS)
            ActionType.CLOSE_APP -> closeCurrentApp()
            ActionType.CLOSE_ALL_APPS -> closeAllApps()
            ActionType.PREVIOUS_APP -> previousApp()
            ActionType.NOTIFICATIONS -> global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            ActionType.QUICK_SETTINGS -> global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
            ActionType.DISMISS_SHADE -> {
                if (Build.VERSION.SDK_INT >= 31) {
                    global(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
                }
            }
            ActionType.SCREENSHOT -> global(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
            ActionType.LOCK_SCREEN -> global(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
            ActionType.POWER_DIALOG -> global(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)
            ActionType.SPLIT_SCREEN -> global(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
            ActionType.FLASHLIGHT -> toggleTorch()
            ActionType.OPEN_CAMERA -> {
                startIntent(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), false)
            }
            ActionType.ASSISTANT -> {
                if (!startIntent(Intent(Intent.ACTION_VOICE_COMMAND), true)) {
                    startIntent(Intent(Intent.ACTION_ASSIST), false)
                }
            }
            ActionType.VOLUME_UP -> volume(AudioManager.ADJUST_RAISE)
            ActionType.VOLUME_DOWN -> volume(AudioManager.ADJUST_LOWER)
            ActionType.VOLUME_PANEL -> volume(AudioManager.ADJUST_SAME)
            ActionType.MUTE_MEDIA -> {
                audio.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI
                )
            }
            ActionType.MEDIA_PLAY_PAUSE -> mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            ActionType.MEDIA_NEXT -> mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            ActionType.MEDIA_PREVIOUS -> mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            ActionType.SCROLL_DOWN -> swipe(true)
            ActionType.SCROLL_UP -> swipe(false)
            ActionType.BRIGHTNESS_UP -> brightness(1)
            ActionType.BRIGHTNESS_DOWN -> brightness(-1)
            ActionType.AUTO_ROTATE -> toggleRotation()
            ActionType.INTERNET_PANEL -> {
                if (Build.VERSION.SDK_INT >= 29) {
                    startIntent(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY), false)
                }
            }
            ActionType.BLUETOOTH_SETTINGS -> {
                startIntent(Intent(Settings.ACTION_BLUETOOTH_SETTINGS), false)
            }
            ActionType.SETTINGS -> {
                startIntent(Intent(Settings.ACTION_SETTINGS), false)
            }
        }
    }

    /** ปิดบริการตัวเอง (Android ไม่อนุญาตให้เปิดกลับเอง ต้องใช้ทางลัดปุ่มเสียงหรือเข้าเมนู) */
    private fun disableService() {
        Toast.makeText(
            service,
            "ปิด One Hand+ แล้ว\nกดปุ่มเพิ่ม+ลดเสียงค้าง 3 วินาที เพื่อเปิดกลับ",
            Toast.LENGTH_LONG
        ).show()
        handler.postDelayed({ service.turnOff() }, 400)
    }

    /**
     * ปิดแอปที่เปิดอยู่ (แบบเดียวกับ Samsung "Close app")
     * แอปทั่วไปสั่งปิดแอปอื่นตรงๆ ไม่ได้ จึงทำแทนผู้ใช้: เปิดแอปล่าสุด → ปัดการ์ดตรงกลางขึ้น → กลับหน้าหลัก
     */
    private fun closeCurrentApp() {
        if (service.isOnHomeOrSelf()) {
            toast("ไม่มีแอปที่ต้องปิด")
            return
        }
        service.forgetCurrentApp()
        global(AccessibilityService.GLOBAL_ACTION_RECENTS)
        handler.postDelayed({
            val b = service.screenBounds()
            val x = b.width() / 2f
            val path = Path()
            path.moveTo(x, b.height() * 0.55f)
            path.lineTo(x, b.height() * 0.05f)
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, 160L))
                .build()
            val ok = service.dispatchGesture(gesture, object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    handler.postDelayed({ global(AccessibilityService.GLOBAL_ACTION_HOME) }, 450)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    global(AccessibilityService.GLOBAL_ACTION_HOME)
                }
            }, null)
            if (!ok) global(AccessibilityService.GLOBAL_ACTION_HOME)
        }, 600)
    }

    /** ปิดแอปทั้งหมด: เปิดแอปล่าสุด → หาปุ่ม "ล้างทั้งหมด" (ถังขยะ) แล้วกด */
    private fun closeAllApps() {
        service.clearAppHistory()
        global(AccessibilityService.GLOBAL_ACTION_RECENTS)
        handler.postDelayed({ tryClearAll(0) }, 600)
    }

    private fun tryClearAll(attempt: Int) {
        val node = service.findClearAllButton()
        if (node != null && clickNode(node)) return
        if (attempt < 2) {
            handler.postDelayed({ tryClearAll(attempt + 1) }, 350)
            return
        }
        // หาปุ่มไม่เจอ: MagicOS วางปุ่มถังขยะไว้ตรงกลางด้านล่างของหน้าแอปล่าสุด
        val b = service.screenBounds()
        tap(b.width() / 2f, b.height() * 0.91f)
    }

    private fun clickNode(start: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = start
        var depth = 0
        while (n != null && depth < 5) {
            if (n.isClickable) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            n = n.parent
            depth++
        }
        return false
    }

    private fun tap(x: Float, y: Float) {
        val path = Path()
        path.moveTo(x, y)
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 50L))
            .build()
        service.dispatchGesture(gesture, null, null)
    }

    private fun global(action: Int) {
        service.performGlobalAction(action)
    }

    private fun previousApp() {
        val pkg = service.previousAppPackage()
        if (pkg != null && launchApp(pkg, true)) return
        // fallback: กด Recents 2 ครั้ง (วิธีมาตรฐานของ Android)
        global(AccessibilityService.GLOBAL_ACTION_RECENTS)
        handler.postDelayed({ global(AccessibilityService.GLOBAL_ACTION_RECENTS) }, 350)
    }

    private fun launchApp(pkg: String, silent: Boolean): Boolean {
        val i = service.packageManager.getLaunchIntentForPackage(pkg)
        if (i == null) {
            if (!silent) toast("ไม่พบแอปนี้ในเครื่อง")
            return false
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return try {
            service.startActivity(i)
            true
        } catch (e: Exception) {
            if (!silent) toast("เปิดแอปไม่ได้")
            false
        }
    }

    private fun startIntent(i: Intent, silent: Boolean): Boolean {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            service.startActivity(i)
            true
        } catch (e: Exception) {
            if (!silent) toast("ไม่พบแอปที่รองรับคำสั่งนี้")
            false
        }
    }

    private fun toggleTorch() {
        val id = torchId
        if (id == null) {
            toast("ไม่พบไฟแฟลช")
            return
        }
        try {
            val target = !torchOn
            camera.setTorchMode(id, target)
            torchOn = target
        } catch (e: Exception) {
            toast("เปิดไฟฉายไม่ได้ (กล้องอาจถูกใช้งานอยู่)")
        }
    }

    private fun volume(direction: Int) {
        audio.adjustSuggestedStreamVolume(
            direction, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI
        )
    }

    private fun mediaKey(code: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    /** contentDown = true: เลื่อนดูเนื้อหาด้านล่าง (นิ้วปัดขึ้น) */
    private fun swipe(contentDown: Boolean) {
        val b = service.screenBounds()
        val x = b.width() / 2f
        val yLow = b.height() * 0.70f
        val yHigh = b.height() * 0.30f
        val path = Path()
        if (contentDown) {
            path.moveTo(x, yLow)
            path.lineTo(x, yHigh)
        } else {
            path.moveTo(x, yHigh)
            path.lineTo(x, yLow)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 250L))
            .build()
        service.dispatchGesture(gesture, null, null)
    }

    private fun brightness(dir: Int) {
        if (!Settings.System.canWrite(service)) {
            askWriteSettings()
            return
        }
        val cr = service.contentResolver
        Settings.System.putInt(
            cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
        val max = brightnessMax()
        val cur = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, max / 2)
        val step = (max / 10).coerceAtLeast(1)
        val next = (cur + dir * step).coerceIn(1, max)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, next)
        toast("ความสว่าง " + (next * 100 / max) + "%")
    }

    private fun brightnessMax(): Int {
        val res = Resources.getSystem()
        val id = res.getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
        if (id == 0) return 255
        return try {
            res.getInteger(id).coerceAtLeast(1)
        } catch (e: Exception) {
            255
        }
    }

    private fun toggleRotation() {
        if (!Settings.System.canWrite(service)) {
            askWriteSettings()
            return
        }
        val cr = service.contentResolver
        val on = Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
        Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, if (on) 0 else 1)
        toast(if (on) "ปิดหมุนจออัตโนมัติแล้ว" else "เปิดหมุนจออัตโนมัติแล้ว")
    }

    private fun askWriteSettings() {
        toast("กรุณาอนุญาต \"แก้ไขการตั้งค่าระบบ\" ให้ One Hand+ ก่อน")
        startIntent(
            Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + service.packageName)),
            true
        )
    }

    private fun toast(msg: String) {
        handler.post { Toast.makeText(service, msg, Toast.LENGTH_SHORT).show() }
    }

    companion object {
        private const val TAG = "OneHandAction"
    }
}
