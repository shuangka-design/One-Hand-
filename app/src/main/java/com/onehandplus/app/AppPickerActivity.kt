package com.onehandplus.app

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class AppPickerActivity : AppCompatActivity() {

    private class AppItem(val pkg: String, val label: String, val icon: Drawable)

    private val items = ArrayList<AppItem>()
    private val selected = HashSet<String>()
    private var multi = false
    private lateinit var adapter: AppAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        multi = intent.getBooleanExtra(EXTRA_MULTI, false)
        val initial = intent.getStringArrayListExtra(EXTRA_PACKAGES)
        if (initial != null) selected.addAll(initial)
        title = if (multi) "เลือกแอปที่จะซ่อนแถบ" else "เลือกแอปที่จะเปิด"

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        val progress = ProgressBar(this)
        val list = ListView(this)
        root.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        if (multi) {
            val btn = Button(this)
            btn.text = "บันทึก"
            btn.setOnClickListener {
                setResult(RESULT_OK, Intent().putStringArrayListExtra(EXTRA_PACKAGES, ArrayList(selected)))
                finish()
            }
            root.addView(btn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        setContentView(root)

        adapter = AppAdapter()
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ ->
            val item = items[position]
            if (multi) {
                if (!selected.remove(item.pkg)) selected.add(item.pkg)
                adapter.notifyDataSetChanged()
            } else {
                setResult(RESULT_OK, Intent().putExtra(EXTRA_PACKAGE, item.pkg))
                finish()
            }
        }

        val myPkg = packageName
        val preselected = HashSet(selected)
        Thread {
            val pm = packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val pkgs = pm.queryIntentActivities(launcherIntent, 0)
                .map { it.activityInfo.packageName }
                .distinct()
                .filter { it != myPkg }
            val loaded = ArrayList<AppItem>()
            for (p in pkgs) {
                try {
                    val ai = pm.getApplicationInfo(p, 0)
                    loaded.add(AppItem(p, pm.getApplicationLabel(ai).toString(), pm.getApplicationIcon(ai)))
                } catch (e: Exception) {
                    // ข้ามแอปที่อ่านไม่ได้
                }
            }
            loaded.sortWith(compareBy<AppItem>({ !preselected.contains(it.pkg) }, { it.label.lowercase() }))
            runOnUiThread {
                items.clear()
                items.addAll(loaded)
                progress.visibility = View.GONE
                adapter.notifyDataSetChanged()
            }
        }.start()
    }

    private inner class AppAdapter : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = (convertView as? LinearLayout) ?: createRow()
            val item = items[position]
            (row.getChildAt(0) as ImageView).setImageDrawable(item.icon)
            (row.getChildAt(1) as TextView).text = item.label
            val cb = row.getChildAt(2) as CheckBox
            cb.visibility = if (multi) View.VISIBLE else View.GONE
            cb.isChecked = selected.contains(item.pkg)
            return row
        }
    }

    private fun createRow(): LinearLayout {
        val d = resources.displayMetrics.density
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding((16 * d).toInt(), (10 * d).toInt(), (16 * d).toInt(), (10 * d).toInt())

        val icon = ImageView(this)
        row.addView(icon, LinearLayout.LayoutParams((40 * d).toInt(), (40 * d).toInt()))

        val label = TextView(this)
        label.textSize = 16f
        label.setPadding((16 * d).toInt(), 0, 0, 0)
        row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val cb = CheckBox(this)
        cb.isClickable = false
        cb.isFocusable = false
        row.addView(cb)
        return row
    }

    companion object {
        const val EXTRA_MULTI = "multi"
        const val EXTRA_PACKAGE = "package"
        const val EXTRA_PACKAGES = "packages"

        fun single(c: Context): Intent = Intent(c, AppPickerActivity::class.java)

        fun multi(c: Context, selected: ArrayList<String>): Intent =
            Intent(c, AppPickerActivity::class.java)
                .putExtra(EXTRA_MULTI, true)
                .putStringArrayListExtra(EXTRA_PACKAGES, selected)
    }
}
