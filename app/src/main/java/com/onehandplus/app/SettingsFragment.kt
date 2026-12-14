package com.onehandplus.app

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreferenceCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class SettingsFragment : PreferenceFragmentCompat() {

    private var pendingKey: String? = null

    private val pickApp = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val key = pendingKey
        pendingKey = null
        if (key != null && res.resultCode == Activity.RESULT_OK) {
            val pkg = res.data?.getStringExtra(AppPickerActivity.EXTRA_PACKAGE)
            if (pkg != null) {
                findPreference<ListPreference>(key)?.value = Actions.APP_PREFIX + pkg
            }
        }
    }

    private val pickExcluded = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val list = res.data?.getStringArrayListExtra(AppPickerActivity.EXTRA_PACKAGES)
            if (list != null) {
                Prefs.sp(requireContext()).edit().putStringSet(Prefs.EXCLUDED_APPS, list.toSet()).apply()
                updateExcludedSummary()
            }
        }
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        pendingKey = savedInstanceState?.getString(STATE_PENDING)
        buildScreen()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_PENDING, pendingKey)
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
        updateExcludedSummary()
    }

    private fun buildScreen() {
        val ctx = preferenceManager.context
        val sp = Prefs.sp(ctx)
        val screen = preferenceManager.createPreferenceScreen(ctx)
        preferenceScreen = screen

        // ---------- สถานะ ----------
        val status = screen.addCategory("สถานะและสิทธิ์")
        status.addAction(KEY_STATUS_SERVICE, "บริการ One Hand+", "") { requestAccessibility() }
        status.addAction(KEY_STATUS_BATTERY, "ทำงานเบื้องหลังได้ตลอด", "") { requestBatteryExemption() }
        status.addAction(KEY_STATUS_WRITE, "สิทธิ์แก้ไขการตั้งค่าระบบ", "") { requestWriteSettings() }
        status.addAction(KEY_TURN_OFF, "ปิด One Hand+ ตอนนี้", "ใช้ก่อนเปิดแอปธนาคาร") { turnOffNow() }
        status.addAction("volume_shortcut", "ตั้งทางลัดปุ่มเสียง (เปิด/ปิดเร็ว)", "กดปุ่มเพิ่ม+ลดเสียงค้าง 3 วินาที เพื่อเปิด/ปิด One Hand+") { showShortcutGuide() }
        status.addAction("honor_guide", "วิธีตั้งค่าสำหรับ HONOR / MagicOS", "อ่านก่อนใช้งานครั้งแรก") { showHonorGuide() }

        // ---------- โปรไฟล์จอพับ ----------
        val general = screen.addCategory("จอพับ (Magic V5)")
        val sepPref = general.addSwitch(
            Prefs.SEPARATE_COVER, "แยกการตั้งค่าจอนอก", false,
            "ตั้งแถบและท่าทางแยกกันระหว่างจอใน (กาง) กับจอนอก (พับ)"
        )
        sepPref.setOnPreferenceChangeListener { _, _ ->
            view?.post { buildScreen() }
            true
        }
        val separate = sp.getBoolean(Prefs.SEPARATE_COVER, false)
        val profile = if (separate) {
            sp.getString(Prefs.EDIT_PROFILE, Prefs.PROFILE_MAIN) ?: Prefs.PROFILE_MAIN
        } else {
            Prefs.PROFILE_MAIN
        }
        if (separate) {
            val prof = general.addList(
                Prefs.EDIT_PROFILE, "กำลังแก้ไขการตั้งค่าของ",
                arrayOf<CharSequence>("จอใน (กางออก)", "จอนอก (พับ)"),
                arrayOf<CharSequence>(Prefs.PROFILE_MAIN, Prefs.PROFILE_COVER),
                Prefs.PROFILE_MAIN
            )
            prof.setOnPreferenceChangeListener { _, _ ->
                view?.post { buildScreen() }
                true
            }
        }
        val suffix = when {
            !separate -> ""
            profile == Prefs.PROFILE_COVER -> " · จอนอก"
            else -> " · จอใน"
        }

        // ---------- แถบซ้าย/ขวา ----------
        for (side in Side.values()) {
            val cat = screen.addCategory("แถบ" + side.label + suffix)
            cat.addSwitch(Prefs.k(profile, Prefs.enabledKey(side)), "เปิดใช้แถบ" + side.label, true, null)
            cat.addSeek(Prefs.k(profile, Prefs.posKey(side)), "ตำแหน่งแนวตั้ง (% จากบน)", 0, 100, Prefs.DEF_POS)
            cat.addSeek(Prefs.k(profile, Prefs.heightKey(side)), "ความสูงแถบ (% ของจอ)", 10, 100, Prefs.DEF_HEIGHT)
            cat.addSeek(Prefs.k(profile, Prefs.widthKey(side)), "ความกว้างแถบ (dp)", 4, 40, Prefs.DEF_WIDTH)
            cat.addSeek(Prefs.k(profile, Prefs.alphaKey(side)), "ความทึบ (%) — 0 = มองไม่เห็น", 0, 100, Prefs.DEF_ALPHA)
            cat.addList(Prefs.k(profile, Prefs.colorKey(side)), "สีแถบ", Prefs.COLOR_NAMES, Prefs.COLOR_VALUES, Prefs.DEF_COLOR)

            val gcat = screen.addCategory("ท่าทาง" + side.label + suffix)
            for (g in Gesture.values()) {
                gcat.addActionList(Prefs.k(profile, Prefs.gestureKey(side, g)), g.label, Prefs.defaultAction(g))
            }
        }

        // ---------- การจดจำ ----------
        val rec = screen.addCategory("การจดจำการปัด")
        rec.addList(
            Prefs.LONG_MODE, "วิธีแยกปัดสั้น / ปัดยาว",
            arrayOf<CharSequence>("ตามระยะที่ปัด", "ปัดแล้วค้างนิ้วไว้"),
            arrayOf<CharSequence>(Prefs.LONG_MODE_DISTANCE, Prefs.LONG_MODE_HOLD),
            Prefs.LONG_MODE_DISTANCE
        )
        rec.addSeek(Prefs.LONG_DISTANCE, "ระยะปัดยาว (% ของความกว้างจอ)", 15, 70, Prefs.DEF_LONG_DISTANCE)
        rec.addSeek(Prefs.HOLD_MS, "เวลาค้างนิ้ว (มิลลิวินาที)", 200, 1500, Prefs.DEF_HOLD_MS)
        rec.addSeek(Prefs.MIN_DISTANCE, "ระยะปัดขั้นต่ำ (dp)", 10, 80, Prefs.DEF_MIN_DISTANCE)

        // ---------- การตอบสนอง ----------
        val fb = screen.addCategory("การตอบสนอง")
        fb.addSwitch(Prefs.VIBRATE, "สั่นเมื่อทำคำสั่ง", true, null)
        fb.addSeek(Prefs.VIBRATE_MS, "ความแรงการสั่น (มิลลิวินาที)", 5, 100, Prefs.DEF_VIBRATE_MS)
        fb.addSwitch(Prefs.SHOW_PREVIEW, "แสดงชื่อคำสั่งขณะปัด", true, null)

        // ---------- การซ่อน ----------
        val hide = screen.addCategory("การซ่อนแถบ")
        hide.addSwitch(Prefs.HIDE_ON_LOCKSCREEN, "ซ่อนบนหน้าล็อก", true, null)
        hide.addSwitch(Prefs.HIDE_LANDSCAPE, "ซ่อนเมื่อจอเป็นแนวนอน", false, "เช่น ตอนดูวิดีโอหรือเล่นเกม")
        hide.addAction(KEY_EXCLUDED, "ซ่อนในแอปที่เลือก", "") { openExcludedPicker() }

        // ---------- เกี่ยวกับ ----------
        val about = screen.addCategory("เกี่ยวกับ")
        about.addAction(
            "about", "One Hand+ 1.0",
            "คำสั่งที่ Android ไม่อนุญาตให้แอปทั่วไปทำ: ปิด/เคลียร์แอป, สลับไปแอปถัดไป, เปิด-ปิด Wi-Fi/Bluetooth โดยตรง (ใช้แผงตั้งค่าแทน)"
        ) {}

        updateStatus()
        updateExcludedSummary()
    }

    // ---------------- helpers สร้าง preference ----------------

    private fun PreferenceGroup.addCategory(title: String): PreferenceCategory {
        val c = PreferenceCategory(context)
        c.title = title
        c.isIconSpaceReserved = false
        addPreference(c)
        return c
    }

    private fun PreferenceGroup.addSwitch(key: String, title: String, def: Boolean, summary: String?): SwitchPreferenceCompat {
        val p = SwitchPreferenceCompat(context)
        p.key = key
        p.title = title
        if (summary != null) p.summary = summary
        p.setDefaultValue(def)
        p.isIconSpaceReserved = false
        addPreference(p)
        return p
    }

    private fun PreferenceGroup.addSeek(key: String, title: String, min: Int, max: Int, def: Int): SeekBarPreference {
        val p = SeekBarPreference(context)
        p.key = key
        p.title = title
        p.max = max
        p.min = min
        p.showSeekBarValue = true
        p.updatesContinuously = false
        p.setDefaultValue(def)
        p.isIconSpaceReserved = false
        addPreference(p)
        return p
    }

    private fun PreferenceGroup.addList(
        key: String,
        title: String,
        names: Array<CharSequence>,
        values: Array<CharSequence>,
        def: String
    ): ListPreference {
        val p = ListPreference(context)
        p.key = key
        p.title = title
        p.dialogTitle = title
        p.entries = names
        p.entryValues = values
        p.setDefaultValue(def)
        p.summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
        p.isIconSpaceReserved = false
        addPreference(p)
        return p
    }

    private fun PreferenceGroup.addActionList(key: String, title: String, def: String): ListPreference {
        val p = ListPreference(context)
        p.key = key
        p.title = title
        p.dialogTitle = title
        p.entries = Actions.entries()
        p.entryValues = Actions.entryValues()
        p.setDefaultValue(def)
        p.isIconSpaceReserved = false
        p.summaryProvider = Preference.SummaryProvider<ListPreference> { pref ->
            Actions.label(pref.context, pref.value ?: def)
        }
        p.setOnPreferenceChangeListener { _, newValue ->
            if (newValue == Actions.PICK_APP) {
                pendingKey = key
                pickApp.launch(AppPickerActivity.single(requireContext()))
                false
            } else {
                true
            }
        }
        addPreference(p)
        return p
    }

    private fun PreferenceGroup.addAction(key: String, title: String, summary: String, onClick: () -> Unit): Preference {
        val p = Preference(context)
        p.key = key
        p.title = title
        if (summary.isNotEmpty()) p.summary = summary
        p.isPersistent = false
        p.isIconSpaceReserved = false
        p.setOnPreferenceClickListener {
            onClick()
            true
        }
        addPreference(p)
        return p
    }

    // ---------------- สถานะ / สิทธิ์ ----------------

    private fun updateStatus() {
        val ctx = context ?: return
        findPreference<Preference>(KEY_STATUS_SERVICE)?.summary =
            if (isServiceEnabled(ctx)) "✅ เปิดใช้งานอยู่" else "❌ ยังไม่เปิด — แตะเพื่อเปิด"
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        findPreference<Preference>(KEY_STATUS_BATTERY)?.summary =
            if (pm.isIgnoringBatteryOptimizations(ctx.packageName)) "✅ ไม่ถูกจำกัดแบตเตอรี่"
            else "⚠️ ถูกจำกัด — แตะเพื่อปลดล็อก (กันระบบปิดแอปเอง)"
        findPreference<Preference>(KEY_STATUS_WRITE)?.summary =
            if (Settings.System.canWrite(ctx)) "✅ อนุญาตแล้ว"
            else "⚠️ ยังไม่อนุญาต — จำเป็นสำหรับคำสั่งหมุนจอ / ความสว่าง"
    }

    private fun turnOffNow() {
        val svc = OneHandService.instance
        if (svc == null) {
            android.widget.Toast.makeText(requireContext(), "One Hand+ ปิดอยู่แล้ว", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        svc.turnOff()
        android.widget.Toast.makeText(
            requireContext(),
            "ปิด One Hand+ แล้ว — กดปุ่มเพิ่ม+ลดเสียงค้าง 3 วินาที เพื่อเปิดกลับ",
            android.widget.Toast.LENGTH_LONG
        ).show()
        view?.postDelayed({ updateStatus() }, 600)
    }

    private fun showShortcutGuide() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("ทางลัดปุ่มเสียง")
            .setMessage(
                "ตั้งครั้งเดียว แล้วเปิด/ปิด One Hand+ ได้ทันทีโดยไม่ต้องเข้าเมนู\n\n" +
                    "1) การตั้งค่า › การช่วยการเข้าถึง › One Hand+\n" +
                    "2) เปิด \"ทางลัด One Hand+\" (Shortcut)\n" +
                    "3) เลือก \"กดปุ่มปรับระดับเสียงค้างไว้\" (ปุ่มเพิ่ม+ลดเสียงพร้อมกัน)\n\n" +
                    "วิธีใช้กับแอปธนาคาร:\n" +
                    "• ก่อนเปิดแอปธนาคาร: ปัดท่าที่ตั้งเป็น \"ปิด One Hand+\" (หรือกดปุ่มเสียงค้าง)\n" +
                    "• ใช้แอปธนาคารเสร็จ: กดปุ่มเพิ่ม+ลดเสียงค้าง 3 วินาที เพื่อเปิดกลับ\n\n" +
                    "(ชื่อเมนูอาจต่างเล็กน้อยตามเวอร์ชัน MagicOS)"
            )
            .setPositiveButton("ไปที่การตั้งค่า") { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNegativeButton("ปิด", null)
            .show()
    }

    private fun updateExcludedSummary() {
        val ctx = context ?: return
        val n = Prefs.excludedApps(Prefs.sp(ctx)).size
        findPreference<Preference>(KEY_EXCLUDED)?.summary =
            if (n == 0) "ยังไม่ได้เลือก" else "ซ่อนอยู่ใน $n แอป"
    }

    private fun requestAccessibility() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("ขอใช้สิทธิ์การช่วยการเข้าถึง")
            .setMessage(
                "One Hand+ ต้องใช้สิทธิ์ Accessibility เพื่อ:\n\n" +
                    "• แสดงแถบที่ขอบจอบนทุกแอป\n" +
                    "• กดปุ่มระบบแทนคุณ (ย้อนกลับ, หน้าหลัก, แอปล่าสุด, จับภาพหน้าจอ ฯลฯ)\n" +
                    "• รู้ชื่อแอปที่เปิดอยู่ (สำหรับซ่อนแถบ / สลับแอปก่อนหน้า)\n\n" +
                    "แอปจะดูหน้าจอเฉพาะตอนสั่ง \"ปิดแอปทั้งหมด\" เพื่อหาปุ่มล้างในหน้าแอปล่าสุดเท่านั้น ไม่เก็บ และไม่ส่งข้อมูลออกนอกเครื่อง\n\n" +
                    "ถ้าเปิดไม่ได้ / ขึ้นว่า \"การตั้งค่าที่ถูกจำกัด\" ให้ดูหัวข้อ \"วิธีตั้งค่าสำหรับ HONOR\""
            )
            .setPositiveButton("ไปที่การตั้งค่า") { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNegativeButton("ยกเลิก", null)
            .show()
    }

    private fun requestBatteryExemption() {
        val ctx = requireContext()
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName))
            )
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (e2: Exception) {
                openAppInfo()
            }
        }
    }

    private fun requestWriteSettings() {
        val ctx = requireContext()
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + ctx.packageName)))
        } catch (e: Exception) {
            openAppInfo()
        }
    }

    private fun openAppInfo() {
        val ctx = requireContext()
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
    }

    private fun openExcludedPicker() {
        val ctx = requireContext()
        pickExcluded.launch(AppPickerActivity.multi(ctx, ArrayList(Prefs.excludedApps(Prefs.sp(ctx)))))
    }

    private fun showHonorGuide() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("ตั้งค่าสำหรับ HONOR Magic V5")
            .setMessage(
                "1) ปลดล็อกการตั้งค่าที่ถูกจำกัด (สำคัญมาก เพราะติดตั้งจากไฟล์ APK)\n" +
                    "การตั้งค่า › แอป › One Hand+ › แตะ ⋮ มุมขวาบน › อนุญาตการตั้งค่าที่ถูกจำกัด\n" +
                    "จากนั้นไปที่ การตั้งค่า › การช่วยการเข้าถึง › One Hand+ › เปิด\n\n" +
                    "2) กันระบบปิดแอปเอง\n" +
                    "การตั้งค่า › แบตเตอรี่ › การเปิดแอป (App launch) › One Hand+ › ปิด \"จัดการอัตโนมัติ\" แล้วเปิดทั้ง 3 ตัวเลือก\n" +
                    "และในหน้าแอปล่าสุด ปัดการ์ด One Hand+ ลงเพื่อล็อกไว้\n\n" +
                    "3) กันท่าทางชนกัน\n" +
                    "• ถ้าใช้การนำทางแบบท่าทางของระบบ ให้ลดความสูง/ย้ายตำแหน่งแถบ หรือเปลี่ยนเป็นปุ่มนำทาง 3 ปุ่ม\n" +
                    "• ปิด Multi-Window dock (ปัดจากขอบขวาแล้วค้าง) ที่ การตั้งค่า › คุณสมบัติการช่วยเข้าถึง › หลายหน้าต่าง\n\n" +
                    "4) จอพับ: เปิด \"แยกการตั้งค่าจอนอก\" ถ้าต้องการแถบคนละแบบตอนพับ/กาง\n\n" +
                    "(ชื่อเมนูอาจต่างเล็กน้อยตามเวอร์ชัน MagicOS)"
            )
            .setPositiveButton("เปิดหน้าข้อมูลแอป") { _, _ -> openAppInfo() }
            .setNegativeButton("ปิด", null)
            .show()
    }

    companion object {
        private const val STATE_PENDING = "pending_key"
        private const val KEY_STATUS_SERVICE = "status_service"
        private const val KEY_STATUS_BATTERY = "status_battery"
        private const val KEY_STATUS_WRITE = "status_write"
        private const val KEY_EXCLUDED = "excluded_btn"
        private const val KEY_TURN_OFF = "turn_off_now"

        fun isServiceEnabled(ctx: Context): Boolean {
            val enabled = Settings.Secure.getString(
                ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val me = ComponentName(ctx, OneHandService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
