package com.onehandplus.app

import android.content.Context
import android.os.Build

object Actions {
    const val APP_PREFIX = "app:"
    const val PICK_APP = "pick_app"

    fun available(): List<ActionType> =
        ActionType.values().filter { Build.VERSION.SDK_INT >= it.minSdk }

    fun entries(): Array<CharSequence> {
        val list = ArrayList<CharSequence>()
        for (a in available()) list.add(a.label)
        list.add("เปิดแอป…")
        return list.toTypedArray()
    }

    fun entryValues(): Array<CharSequence> {
        val list = ArrayList<CharSequence>()
        for (a in available()) list.add(a.id)
        list.add(PICK_APP)
        return list.toTypedArray()
    }

    fun label(ctx: Context, value: String?): String {
        if (value == null) return ActionType.NONE.label
        if (value.startsWith(APP_PREFIX)) {
            return "เปิดแอป: " + appName(ctx, value.removePrefix(APP_PREFIX))
        }
        return ActionType.fromId(value)?.label ?: ActionType.NONE.label
    }

    fun appName(ctx: Context, pkg: String): String {
        return try {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }
    }
}
