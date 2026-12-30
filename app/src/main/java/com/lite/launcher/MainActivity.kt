package com.lite.launcher

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*

class MainActivity : Activity() {
    private class App(val name: String, val letter: String, val info: ResolveInfo) {
        val key = info.activityInfo.packageName + "/" + info.activityInfo.name
    }

    private var apps = listOf<App>()
    private var shown = listOf<App>()
    private var letters = listOf<String>()
    private var filter = "★"
    private lateinit var list: ListView
    private lateinit var strip: LinearLayout
    private val prefs by lazy { getSharedPreferences("p", MODE_PRIVATE) }

    private val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(i: Int) = shown[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            val row = old as? TextView ?: text(18f).apply {
                setPadding(dp(20), dp(10), dp(8), dp(10))
                compoundDrawablePadding = dp(16)
                gravity = Gravity.CENTER_VERTICAL
            }
            val icon = shown[i].info.loadIcon(packageManager)
            icon.setBounds(0, 0, dp(40), dp(40))
            row.setCompoundDrawables(icon, null, null, null)
            row.text = shown[i].name
            return row
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            fitsSystemWindows = true
            setBackgroundColor(0x66000000)
        }
        root.addView(TextClock(this).apply {
            format12Hour = "h:mm"
            format24Hour = "HH:mm"
            textSize = 52f
            setTextColor(Color.WHITE)
            setPadding(dp(20), dp(24), 0, 0)
        })
        root.addView(TextClock(this).apply {
            format12Hour = "EEEE d MMMM"
            format24Hour = "EEEE d MMMM"
            setTextColor(Color.WHITE)
            setPadding(dp(20), 0, 0, dp(12))
        })

        val body = LinearLayout(this)
        list = ListView(this).apply {
            divider = null
            isVerticalScrollBarEnabled = false
            adapter = this@MainActivity.adapter
            setOnItemClickListener { _, _, i, _ -> open(shown[i]) }
            setOnItemLongClickListener { _, _, i, _ -> toggle(shown[i]); true }
        }
        strip = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnTouchListener { v, e ->
                if (e.action != MotionEvent.ACTION_UP && letters.isNotEmpty()) {
                    val i = (e.y * letters.size / v.height).toInt().coerceIn(0, letters.size - 1)
                    if (letters[i] != filter) show(letters[i])
                }
                true
            }
        }
        body.addView(list, LinearLayout.LayoutParams(0, -1, 1f))
        body.addView(strip, LinearLayout.LayoutParams(dp(36), -1))
        root.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        show("★")
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = show("★")

    private fun load() {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        apps = packageManager.queryIntentActivities(query, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map {
                val name = it.loadLabel(packageManager).toString().trim()
                var c = name.firstOrNull()?.uppercaseChar() ?: '#'
                if (c in "أإآ") c = 'ا'
                App(name, if (c.isLetter()) c.toString() else "#", it)
            }
            .sortedBy { it.name.lowercase() }
        letters = listOf("★", "☰") + apps.map { it.letter }.distinct().sorted()
        strip.removeAllViews()
        for (l in letters) strip.addView(text(11f).apply {
            text = l
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        show(filter)
    }

    private fun show(f: String) {
        filter = f
        val fav = favorites()
        shown = when (f) {
            "★" -> apps.filter { it.key in fav }.ifEmpty { apps }
            "☰" -> apps
            else -> apps.filter { it.letter == f }
        }
        adapter.notifyDataSetChanged()
        list.setSelection(0)
    }

    private fun favorites() = prefs.getStringSet("fav", emptySet())!!.toMutableSet()

    private fun toggle(app: App) {
        val fav = favorites()
        val added = fav.add(app.key)
        if (!added) fav.remove(app.key)
        prefs.edit().putStringSet("fav", fav).apply()
        Toast.makeText(this, if (added) "انضاف للمفضلة" else "انحذف من المفضلة", Toast.LENGTH_SHORT).show()
        show(filter)
    }

    private fun open(app: App) {
        val a = app.info.activityInfo
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(a.packageName, a.name))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }
    }

    private fun text(size: Float) = TextView(this).apply {
        textSize = size
        setTextColor(Color.WHITE)
        setShadowLayer(4f, 0f, 1f, Color.BLACK)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
