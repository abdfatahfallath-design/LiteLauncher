package com.lite.launcher

import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.Settings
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
    private val icons = HashMap<String, Drawable>()
    private lateinit var root: LinearLayout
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
            row.textSize = 14f + prefs.getInt("size", 44) / 10f
            row.setCompoundDrawables(icon, null, null, null)
            row.text = app.name
            return row
        }
    }

    private fun shape(source: Drawable): Drawable {
        val s = dp(prefs.getInt("size", 44))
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
        val r = s * prefs.getFloat("round", 0.3f)
        Canvas(out).drawRoundRect(0f, 0f, s.toFloat(), s.toFloat(), r, r, paint)
        return BitmapDrawable(resources, out).apply { setBounds(0, 0, s, s) }
    }

    private fun gameMode() = prefs.getBoolean("gameMode", false)

    private fun settings() {
        val items = arrayOf("حجم الأيقونات", "شكل الأيقونات", "خلفية متحركة",
            if (gameMode()) "إيقاف وضع الألعاب" else "تشغيل وضع الألعاب",
            "حجم الساعة", "شكل الساعة", "لون الساعة", "تعتيم الخلفية", "بحث عن تطبيق")
        AlertDialog.Builder(this).setTitle("الإعدادات").setItems(items) { _, w ->
            when (w) {
                0 -> choose(arrayOf("صغير", "وسط", "كبير", "كبير جداً")) {
                    save("size", intArrayOf(36, 44, 56, 68)[it])
                }
                1 -> choose(arrayOf("دائري", "زوايا ناعمة", "مربع")) {
                    prefs.edit().putFloat("round", floatArrayOf(0.5f, 0.3f, 0.06f)[it]).apply()
                    refresh()
                }
                2 -> runCatching { startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) }
                    .onFailure { runCatching { startActivity(Intent(Intent.ACTION_SET_WALLPAPER)) } }
                3 -> {
                    prefs.edit().putBoolean("gameMode", !gameMode()).apply()
                    refresh()
                }
                4 -> choose(arrayOf("صغيرة", "وسط", "كبيرة", "ضخمة")) {
                    save("clockSize", intArrayOf(36, 52, 68, 84)[it])
                }
                5 -> choose(arrayOf("رقمية", "عقارب", "الاثنين", "بدون ساعة")) { save("clock", it) }
                6 -> choose(arrayOf("أبيض", "برتقالي", "أخضر", "سماوي", "أحمر")) {
                    save("color", intArrayOf(Color.WHITE, 0xFFFF8C14.toInt(), Color.GREEN, Color.CYAN, Color.RED)[it])
                }
                7 -> choose(arrayOf("بدون", "خفيف", "غامق")) {
                    save("dim", intArrayOf(0, 0x33000000, 0x99000000.toInt())[it])
                }
                8 -> search()
            }
        }.show()
    }

    private fun choose(names: Array<String>, done: (Int) -> Unit) {
        AlertDialog.Builder(this).setItems(names) { _, i -> done(i) }.show()
    }

    private fun refresh() {
        icons.clear()
        filter = "★"
        recreate()
    }

    private fun save(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
        refresh()
    }

    private fun bgColor() = if (gameMode()) Color.BLACK else prefs.getInt("dim", 0x33000000)

    private fun search() {
        val input = EditText(this).apply { hint = "اسم التطبيق"; setSingleLine() }
        AlertDialog.Builder(this).setTitle("بحث").setView(input)
            .setPositiveButton("ابحث") { _, _ -> show("?" + input.text.toString().trim()) }
            .show()
    }

    private fun isGame(app: App): Boolean {
        val info = app.info.activityInfo.applicationInfo
        @Suppress("DEPRECATION")
        val flag = info.flags and ApplicationInfo.FLAG_IS_GAME != 0
        return flag || (Build.VERSION.SDK_INT >= 26 && info.category == ApplicationInfo.CATEGORY_GAME) ||
            app.key in prefs.getStringSet("games", emptySet())!!
    }

    private fun menu(app: App) {
        choose(arrayOf("المفضلة: إضافة أو حذف", "ألعابي: إضافة أو حذف", "معلومات التطبيق أو حذفه")) {
            when (it) {
                0 -> toggle(app, "fav")
                1 -> toggle(app, "games")
                else -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + app.info.activityInfo.packageName)))
            }
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            fitsSystemWindows = true
            setBackgroundColor(bgColor())
        }

        val times = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val style = prefs.getInt("clock", 0)
        val clockSize = prefs.getInt("clockSize", 52)
        val color = prefs.getInt("color", Color.WHITE)
        times.addView(TextClock(this).apply {
            format12Hour = "h:mm"
            format24Hour = "HH:mm"
            textSize = clockSize.toFloat()
            setTextColor(color)
            visibility = if (style == 1 || style == 3) View.GONE else View.VISIBLE
            setOnClickListener {
                runCatching { startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
            }
        })
        times.addView(TextClock(this).apply {
            format12Hour = "EEEE d MMMM"
            format24Hour = "EEEE d MMMM"
            setTextColor(color)
        })
        times.addView(text(16f).apply {
            text = "⚙ الإعدادات"
            setPadding(0, dp(10), dp(16), dp(6))
            setOnClickListener { settings() }
        })
        @Suppress("DEPRECATION")
        val analog = AnalogClock(this).apply {
            setOnClickListener {
                runCatching { startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
            }
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(6))
        }
        header.addView(times, LinearLayout.LayoutParams(0, -2, 1f))
        if (style == 1 || style == 2) {
            val side = dp(clockSize * 2)
            header.addView(analog, LinearLayout.LayoutParams(side, side))
        }
        root.addView(header)

        val body = LinearLayout(this)
        list = ListView(this).apply {
            divider = null
            isVerticalScrollBarEnabled = false
            adapter = this@MainActivity.adapter
            setOnItemClickListener { _, _, i, _ -> open(shown[i]) }
            setOnItemLongClickListener { _, _, i, _ -> menu(shown[i]); true }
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
        shown = if (f.startsWith("?")) apps.filter { it.name.contains(f.drop(1), true) }
        else if (gameMode()) apps.filter { isGame(it) } else when (f) {
            "★" -> apps.filter { it.key in fav }.ifEmpty { apps }
            "☰" -> apps
            else -> apps.filter { it.letter == f }
        }
        adapter.notifyDataSetChanged()
        list.setSelection(0)
    }

    private fun favorites() = prefs.getStringSet("fav", emptySet())!!.toMutableSet()

    private fun toggle(app: App, name: String) {
        val set = prefs.getStringSet(name, emptySet())!!.toMutableSet()
        val added = set.add(app.key)
        if (!added) set.remove(app.key)
        prefs.edit().putStringSet(name, set).apply()
        Toast.makeText(this, if (added) "تمت الإضافة" else "تم الحذف", Toast.LENGTH_SHORT).show()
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
