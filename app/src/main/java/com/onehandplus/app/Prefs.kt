package com.onehandplus.app

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import androidx.preference.PreferenceManager

object Prefs {
    const val PROFILE_MAIN = "main"
    const val PROFILE_COVER = "cover"

    const val SEPARATE_COVER = "separate_cover"
    const val EDIT_PROFILE = "edit_profile"
    const val VIBRATE = "vibrate"
    const val VIBRATE_MS = "vibrate_ms"
    const val SHOW_PREVIEW = "show_preview"
    const val LONG_MODE = "long_mode"
    const val LONG_MODE_DISTANCE = "distance"
    const val LONG_MODE_HOLD = "hold"
    const val LONG_DISTANCE = "long_distance"
    const val HOLD_MS = "hold_ms"
    const val MIN_DISTANCE = "min_distance"
    const val HIDE_LANDSCAPE = "hide_landscape"
    const val HIDE_ON_LOCKSCREEN = "hide_on_lockscreen"
    const val EXCLUDED_APPS = "excluded_apps"

    const val DEF_POS = 50
    const val DEF_HEIGHT = 35
    const val DEF_WIDTH = 14
    const val DEF_ALPHA = 30
    const val DEF_COLOR = "#FFFFFF"
    const val DEF_VIBRATE_MS = 25
    const val DEF_LONG_DISTANCE = 35
    const val DEF_HOLD_MS = 450
    const val DEF_MIN_DISTANCE = 24

    val COLOR_NAMES = arrayOf<CharSequence>(
        "ขาว", "เทา", "ดำ", "น้ำเงิน", "ฟ้า", "เขียว", "เหลือง", "ส้ม", "แดง", "ชมพู", "ม่วง"
    )
    val COLOR_VALUES = arrayOf<CharSequence>(
        "#FFFFFF", "#9E9E9E", "#000000", "#1E88E5", "#29B6F6", "#43A047",
        "#FDD835", "#FB8C00", "#E53935", "#EC407A", "#8E24AA"
    )

    fun sp(c: Context): SharedPreferences = PreferenceManager.getDefaultSharedPreferences(c)

    /** key แยกตามโปรไฟล์จอ (จอใน = ไม่มี prefix, จอนอก = "cover_") */
    fun k(profile: String, base: String): String =
        if (profile == PROFILE_COVER) "cover_$base" else base

    fun enabledKey(s: Side) = "${s.id}_enabled"
    fun posKey(s: Side) = "${s.id}_pos"
    fun heightKey(s: Side) = "${s.id}_height"
    fun widthKey(s: Side) = "${s.id}_width"
    fun alphaKey(s: Side) = "${s.id}_alpha"
    fun colorKey(s: Side) = "${s.id}_color"
    fun gestureKey(s: Side, g: Gesture) = "${s.id}_g_${g.id}"

    fun defaultAction(g: Gesture): String = when (g) {
        Gesture.STRAIGHT_SHORT -> ActionType.BACK
        Gesture.UP_SHORT -> ActionType.HOME
        Gesture.DOWN_SHORT -> ActionType.RECENTS
        Gesture.STRAIGHT_LONG -> ActionType.PREVIOUS_APP
        Gesture.UP_LONG -> ActionType.NOTIFICATIONS
        Gesture.DOWN_LONG -> ActionType.SCREENSHOT
    }.id

    fun actionFor(sp: SharedPreferences, profile: String, side: Side, g: Gesture): String {
        val def = defaultAction(g)
        return sp.getString(k(profile, gestureKey(side, g)), def) ?: def
    }

    fun activeProfile(sp: SharedPreferences, isCoverScreen: Boolean): String =
        if (sp.getBoolean(SEPARATE_COVER, false) && isCoverScreen) PROFILE_COVER else PROFILE_MAIN

    fun excludedApps(sp: SharedPreferences): Set<String> =
        sp.getStringSet(EXCLUDED_APPS, emptySet()) ?: emptySet()

    fun parseColor(s: String?): Int = try {
        Color.parseColor(s ?: DEF_COLOR)
    } catch (e: Exception) {
        Color.WHITE
    }
}
