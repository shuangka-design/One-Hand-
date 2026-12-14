package com.onehandplus.app

enum class Side(val id: String, val label: String) {
    LEFT("left", "ขอบซ้าย"),
    RIGHT("right", "ขอบขวา")
}

enum class Gesture(val id: String, val label: String, val isLong: Boolean) {
    STRAIGHT_SHORT("straight_short", "ปัดตรง (สั้น)", false),
    UP_SHORT("up_short", "ปัดเฉียงขึ้น (สั้น)", false),
    DOWN_SHORT("down_short", "ปัดเฉียงลง (สั้น)", false),
    STRAIGHT_LONG("straight_long", "ปัดตรง (ยาว / ค้าง)", true),
    UP_LONG("up_long", "ปัดเฉียงขึ้น (ยาว / ค้าง)", true),
    DOWN_LONG("down_long", "ปัดเฉียงลง (ยาว / ค้าง)", true)
}

enum class ActionType(val id: String, val label: String, val minSdk: Int) {
    NONE("none", "ไม่ทำอะไร", 28),
    DISABLE_SERVICE("disable_service", "ปิด One Hand+ (ก่อนใช้แอปธนาคาร)", 28),
    BACK("back", "ย้อนกลับ", 28),
    HOME("home", "หน้าหลัก", 28),
    RECENTS("recents", "แอปล่าสุด (Recents)", 28),
    CLOSE_APP("close_app", "ปิดแอปที่เปิดอยู่ (Close app)", 28),
    CLOSE_ALL_APPS("close_all_apps", "ปิดแอปทั้งหมด (Clear all)", 28),
    PREVIOUS_APP("previous_app", "สลับไปแอปก่อนหน้า", 28),
    NOTIFICATIONS("notifications", "เปิดแถบการแจ้งเตือน", 28),
    QUICK_SETTINGS("quick_settings", "เปิดแผงตั้งค่าด่วน", 28),
    DISMISS_SHADE("dismiss_shade", "ปิดแถบการแจ้งเตือน", 31),
    SCREENSHOT("screenshot", "จับภาพหน้าจอ", 28),
    LOCK_SCREEN("lock_screen", "ปิดหน้าจอ / ล็อกเครื่อง", 28),
    POWER_DIALOG("power_dialog", "เมนูปิดเครื่อง", 28),
    SPLIT_SCREEN("split_screen", "แบ่งหน้าจอ", 28),
    FLASHLIGHT("flashlight", "เปิด/ปิดไฟฉาย", 28),
    OPEN_CAMERA("camera", "เปิดกล้อง", 28),
    ASSISTANT("assistant", "ผู้ช่วยเสียง", 28),
    VOLUME_UP("volume_up", "เพิ่มเสียง", 28),
    VOLUME_DOWN("volume_down", "ลดเสียง", 28),
    VOLUME_PANEL("volume_panel", "แสดงแผงปรับเสียง", 28),
    MUTE_MEDIA("mute_media", "ปิด/เปิดเสียงสื่อ", 28),
    MEDIA_PLAY_PAUSE("media_play_pause", "เล่น/หยุดเพลง", 28),
    MEDIA_NEXT("media_next", "เพลงถัดไป", 28),
    MEDIA_PREVIOUS("media_previous", "เพลงก่อนหน้า", 28),
    SCROLL_DOWN("scroll_down", "เลื่อนหน้าจอลง", 28),
    SCROLL_UP("scroll_up", "เลื่อนหน้าจอขึ้น", 28),
    BRIGHTNESS_UP("brightness_up", "เพิ่มความสว่าง", 28),
    BRIGHTNESS_DOWN("brightness_down", "ลดความสว่าง", 28),
    AUTO_ROTATE("auto_rotate", "เปิด/ปิดหมุนจออัตโนมัติ", 28),
    INTERNET_PANEL("internet_panel", "แผง Wi-Fi / อินเทอร์เน็ต", 29),
    BLUETOOTH_SETTINGS("bluetooth", "ตั้งค่า Bluetooth", 28),
    SETTINGS("settings", "เปิดการตั้งค่า", 28);

    companion object {
        fun fromId(id: String?): ActionType? = values().firstOrNull { it.id == id }
    }
}
