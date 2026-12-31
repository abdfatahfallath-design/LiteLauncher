package com.lite.launcher

import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.view.*
import android.widget.*

class MainActivity : Activity() {
    private class App(val name: String, val letter: String, val info: ResolveInfo) {
        val key = info.activityInfo.packageName + "/" + info.activityInfo.name
    }

    private var apps = listOf<App>()
    private var shown = listOf<App>()
    private var letters = listOf<String>()
    private var filter = "★"
    private val icons = HashMap<String, Drawable>()
    private lateinit var list: ListView
    private lateinit var strip: LinearLayout
    private val prefs by lazy { getSharedPreferences("p", MODE_PRIVATE) }

    private val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(i: Int) = shown[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            val row = old as? TextView ?: text(18f).apply {
                setPadding(dp(20), dp(9), dp(8), dp(9))
                compoundDrawablePadding = dp(16)
                gravity = Gravity.CENTER_VERTICAL
                maxLines = 1
            }
            val app = shown[i]
            val icon = icons.getOrPut(app.key) { shape(app.info.loadIcon(packageManager)) }
            row.setCompoundDrawables(icon, null, null, null)
            row.text = app.name
            return row
        }
    }

    private fun shape(source: Drawable): Drawable {
        val s = dp(44)
        val raw = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(raw)
        if (Build.VERSION.SDK_INT >= 26 && source is AdaptiveIconDrawable) {
            listOfNotNull(source.background, source.foreground).forEach {
                it.setBounds(-s / 4, -s / 4, s + s / 4, s + s / 4)
                it.draw(c)
            }
        } else {
            c.drawColor(Color.WHITE)
            source.setBounds(s / 12, s / 12, s - s / 12, s - s / 12)
            source.draw(c)
        }
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = BitmapShader(raw, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        Canvas(out).drawRoundRect(0f, 0f, s.toFloat(), s.toFloat(), s * 0.3f, s * 0.3f, paint)
        return BitmapDrawable(resources, out).apply { setBounds(0, 0, s, s) }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            fitsSystemWindows = true
            setBackgroundColor(0x33000000)
        }

        val times = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        times.addView(TextClock(this).apply {
            format12Hour = "h:mm"
            format24Hour = "HH:mm"
            textSize = 52f
            setTextColor(Color.WHITE)
        })
        times.addView(TextClock(this).apply {
            format12Hour = "EEEE d MMMM"
            format24Hour = "EEEE d MMMM"
            setTextColor(Color.WHITE)
            setOnLongClickListener { pickWallpaper(); true }
        })

        @Suppress("DEPRECATION")
        val analog = AnalogClock(this).apply {
            setOnClickListener {
                runCatching { startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
            }
        }

        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(12))
        }
        header.addView(times, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(analog, LinearLayout.LayoutParams(dp(96), dp(96)))
        root.addView(header)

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

    private fun pickWallpaper() {
        runCatching { startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) }
            .onFailure { runCatching { startActivity(Intent(Intent.ACTION_SET_WALLPAPER)) } }
    }

    override fun onResume() {
        super.onResume()
        // نشيل الجمر عشان تبان خلفيتك المتحركة
        val content = findViewById<ViewGroup>(android.R.id.content)
        for (i in content.childCount - 1 downTo 0) {
            if (content.getChildAt(i).javaClass.simpleName == "Embers") content.removeViewAt(i)
        }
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
