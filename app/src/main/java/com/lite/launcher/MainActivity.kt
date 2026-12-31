package com.lite.launcher

import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.net.Uri
import android.provider.Settings
import java.util.Calendar
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.provider.AlarmClock
import android.content.Intent
import android.content.pm.ResolveInfo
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
    private var hiddenApps = listOf<App>()
    private var downX = 0f
    private var downY = 0f
    private var moving = false
    private var shown = listOf<App>()
    private var letters = listOf<String>()
    private var filter = "★"
    private val icons = HashMap<String, Drawable>()
    private lateinit var screen: FrameLayout
    private lateinit var header: LinearLayout
    private lateinit var list: GridView
    private lateinit var strip: LinearLayout
    private val prefs by lazy { getSharedPreferences("p", MODE_PRIVATE) }

    private val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(i: Int) = shown[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            val single = num("cols", 1) == 1
            val row = old as? TextView ?: text(16f).apply {
                setPadding(dp(if (single) 20 else 2), dp(num("gap", 9)), dp(2), dp(num("gap", 9)))
                compoundDrawablePadding = dp(if (single) 16 else 4)
                gravity = if (single) Gravity.CENTER_VERTICAL else Gravity.CENTER_HORIZONTAL
                maxLines = 1
            }
            val app = shown[i]
            val icon = icons.getOrPut(app.key) {
                val file = iconFile(app.key)
                if (file.exists()) shape(BitmapDrawable(resources, BitmapFactory.decodeFile(file.path)), true)
                else shape(app.info.loadIcon(packageManager))
            }
            row.textSize = num("textSize", if (single) 18 else 12).toFloat()
            row.setTextColor(num("appColor", Color.WHITE))
            if (single) row.setCompoundDrawables(icon, null, null, null)
            else row.setCompoundDrawables(null, icon, null, null)
            row.text = if (prefs.getBoolean("names", true)) app.name else ""
            return row
        }
    }

    private fun num(key: String, def: Int) = prefs.getInt(key, def)

    // ساعة عقارب مرسومة
    private inner class Dial(private val color: Int) : View(this@MainActivity) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: Canvas) {
            val r = width / 2f
            p.color = color
            p.style = Paint.Style.STROKE
            p.strokeWidth = r * 0.05f
            c.drawCircle(r, r, r * 0.95f, p)
            for (i in 0 until 12) {
                c.drawLine(r, r * 0.12f, r, r * 0.22f, p)
                c.rotate(30f, r, r)
            }
            val now = Calendar.getInstance()
            val minute = now.get(Calendar.MINUTE)
            fun hand(angle: Float, length: Float, w: Float) {
                p.strokeWidth = r * w
                c.save()
                c.rotate(angle, r, r)
                c.drawLine(r, r, r, r - r * length, p)
                c.restore()
            }
            hand((now.get(Calendar.HOUR) + minute / 60f) * 30f, 0.45f, 0.09f)
            hand(minute * 6f, 0.7f, 0.05f)
            postInvalidateDelayed(15000)
        }
    }

    private fun slider(title: String, key: String, min: Int, max: Int, def: Int) {
        val bar = SeekBar(this)
        bar.max = max - min
        bar.progress = num(key, def) - min
        bar.setPadding(dp(24), dp(20), dp(24), dp(20))
        AlertDialog.Builder(this).setTitle(title).setView(bar)
            .setPositiveButton("حفظ") { _, _ -> save(key, bar.progress + min) }
            .show()
    }

    private fun colorPicker(key: String) {
        var color = num(key, Color.WHITE)
        val preview = TextView(this).apply { text = "12:30  أبجد"; textSize = 32f; gravity = Gravity.CENTER }
        preview.setBackgroundColor(Color.DKGRAY)
        preview.setTextColor(color)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(preview)
        for ((label, shift) in listOf("أحمر" to 16, "أخضر" to 8, "أزرق" to 0)) {
            box.addView(TextView(this).apply { text = label; setPadding(dp(24), dp(10), dp(24), 0) })
            box.addView(SeekBar(this).apply {
                max = 255
                progress = color shr shift and 255
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(b: SeekBar, v: Int, user: Boolean) {
                        color = color and (255 shl shift).inv() or (v shl shift)
                        preview.setTextColor(color)
                    }
                    override fun onStartTrackingTouch(b: SeekBar) {}
                    override fun onStopTrackingTouch(b: SeekBar) {}
                })
            })
        }
        AlertDialog.Builder(this).setView(box)
            .setPositiveButton("حفظ") { _, _ -> save(key, color) }
            .show()
    }

    private fun moveClock() {
        val layer = View(this).apply { setBackgroundColor(0x22000000) }
        Toast.makeText(this, "اسحب إصبعك للمكان اللي تبيه", Toast.LENGTH_LONG).show()
        layer.setOnTouchListener { _, e ->
            header.x = (e.x - header.width / 2).coerceIn(0f, maxOf(0f, (layer.width - header.width).toFloat()))
            header.y = (e.y - header.height / 2).coerceIn(0f, maxOf(0f, (layer.height - header.height).toFloat()))
            if (e.action == MotionEvent.ACTION_UP) {
                prefs.edit().putFloat("x", header.x).putFloat("y", header.y).apply()
                screen.removeView(layer)
                screen.post { moving = false }
            }
            true
        }
        moving = true
        screen.addView(layer, FrameLayout.LayoutParams(-1, -1))
    }

    private fun shape(source: Drawable, full: Boolean = false): Drawable {
        val s = dp(num("size", 44))
        val raw = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(raw)
        if (Build.VERSION.SDK_INT >= 26 && source is AdaptiveIconDrawable) {
            listOfNotNull(source.background, source.foreground).forEach {
                it.setBounds(-s / 4, -s / 4, s + s / 4, s + s / 4)
                it.draw(c)
            }
        } else if (full) {
            source.setBounds(0, 0, s, s)
            source.draw(c)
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
        val items = arrayOf("تحريك الساعة", "حجم الساعة", "شكل الساعة", "لون الساعة",
            "بداية قائمة التطبيقات", "عدد الأعمدة", "حجم الأيقونات", "شكل الأيقونات",
            "المسافة بين التطبيقات", "حجم الأسماء", "لون الأسماء", "إظهار أو إخفاء الأسماء",
            "خلفية متحركة", "تعتيم الخلفية", "وضع الألعاب", "بحث",
            "التطبيقات المخفية", "نوع الخط", "سحب لليمين يفتح", "سحب لليسار يفتح",
            "مكان شريط الحروف", "نسخ إعداداتي", "استرجاع إعداداتي")
        AlertDialog.Builder(this).setTitle("الإعدادات").setItems(items) { _, w ->
            when (w) {
                0 -> moveClock()
                1 -> slider(items[w], "clockSize", 24, 100, 52)
                2 -> choose(arrayOf("رقمية", "عقارب", "الاثنين", "بدون ساعة")) { save("clock", it) }
                3 -> colorPicker("color")
                4 -> slider(items[w], "top", 0, 450, 160)
                5 -> choose(arrayOf("1 (قائمة)", "2", "3", "4", "5")) { save("cols", it + 1) }
                6 -> slider(items[w], "size", 28, 80, 44)
                7 -> choose(arrayOf("دائري", "زوايا ناعمة", "مربع")) {
                    prefs.edit().putFloat("round", floatArrayOf(0.5f, 0.3f, 0.06f)[it]).apply()
                    refresh()
                }
                8 -> slider(items[w], "gap", 0, 30, 9)
                9 -> slider(items[w], "textSize", 10, 30, 18)
                10 -> colorPicker("appColor")
                11 -> { prefs.edit().putBoolean("names", !prefs.getBoolean("names", true)).apply(); refresh() }
                12 -> runCatching { startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) }
                    .onFailure { runCatching { startActivity(Intent(Intent.ACTION_SET_WALLPAPER)) } }
                13 -> choose(arrayOf("بدون", "خفيف", "غامق")) {
                    save("dim", intArrayOf(0, 0x33000000, 0x99000000.toInt())[it])
                }
                14 -> { prefs.edit().putBoolean("gameMode", !gameMode()).apply(); refresh() }
                15 -> search()
                16 -> pickApp(hiddenApps) { edit("hidden", it.key) }
                17 -> choose(arrayOf("عادي", "رسمي", "آلة كاتبة", "مرح", "خط يد")) { save("font", it) }
                18 -> pickApp(apps) { prefs.edit().putString("swipeR", it.key).apply() }
                19 -> pickApp(apps) { prefs.edit().putString("swipeL", it.key).apply() }
                20 -> choose(arrayOf("يمين", "يسار", "إخفاء")) { save("side", it) }
                21 -> backup()
                22 -> restore()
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
        choose(arrayOf("المفضلة: إضافة أو حذف", "ألعابي: إضافة أو حذف", "معلومات التطبيق أو حذفه",
            "إخفاء التطبيق", "تغيير الاسم", "تغيير الأيقونة", "رجّع الأيقونة الأصلية",
            "ارفعه في المفضلة", "نزّله في المفضلة")) {
            when (it) {
                0 -> toggle(app, "fav")
                1 -> toggle(app, "games")
                2 -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + app.info.activityInfo.packageName)))
                3 -> edit("hidden", app.key)
                4 -> rename(app)
                5 -> {
                    prefs.edit().putString("iconFor", app.key).apply()
                    val pick = Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                    runCatching { startActivityForResult(pick, 1) }
                }
                6 -> { iconFile(app.key).delete(); icons.clear(); adapter.notifyDataSetChanged() }
                7 -> move(app, -1)
                8 -> move(app, 1)
            }
        }
    }

    private fun edit(set: String, key: String) {
        val values = prefs.getStringSet(set, emptySet())!!.toMutableSet()
        if (!values.remove(key)) values.add(key)
        prefs.edit().putStringSet(set, values).apply()
        load()
    }

    private fun pickApp(from: List<App>, done: (App) -> Unit) {
        if (from.isEmpty()) Toast.makeText(this, "القائمة فاضية", Toast.LENGTH_SHORT).show()
        else choose(from.map { it.name }.toTypedArray()) { done(from[it]) }
    }

    private fun rename(app: App) {
        val input = EditText(this).apply { setText(app.name); setSingleLine() }
        AlertDialog.Builder(this).setTitle("الاسم الجديد (فاضي = الأصلي)").setView(input)
            .setPositiveButton("حفظ") { _, _ ->
                val name = input.text.toString().trim()
                val e = prefs.edit()
                if (name.isEmpty()) e.remove("name:" + app.key) else e.putString("name:" + app.key, name)
                e.apply()
                load()
            }.show()
    }

    private fun order() = prefs.getString("order", "")!!.split("\n")

    private fun sortedFavorites(): List<App> {
        val fav = favorites()
        val order = order()
        return apps.filter { it.key in fav }
            .sortedBy { val i = order.indexOf(it.key); if (i < 0) Int.MAX_VALUE else i }
    }

    private fun move(app: App, step: Int) {
        val keys = sortedFavorites().map { it.key }.toMutableList()
        val from = keys.indexOf(app.key)
        val to = from + step
        if (from < 0 || to !in keys.indices) return
        keys.add(to, keys.removeAt(from))
        prefs.edit().putString("order", keys.joinToString("\n")).apply()
        show("★")
    }

    private fun iconFile(key: String) = File(filesDir, "icon_" + key.hashCode())

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        val key = prefs.getString("iconFor", null) ?: return
        runCatching {
            val small = BitmapFactory.Options().apply { inSampleSize = 4 }
            val picture = contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, small) }!!
            iconFile(key).outputStream().use {
                Bitmap.createScaledBitmap(picture, 192, 192, true).compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }.onFailure { Toast.makeText(this, "ما قدرت أقرأ الصورة", Toast.LENGTH_SHORT).show() }
        icons.clear()
        adapter.notifyDataSetChanged()
    }

    private fun font(): Typeface = when (num("font", 0)) {
        1 -> Typeface.SERIF
        2 -> Typeface.MONOSPACE
        3 -> Typeface.create("casual", Typeface.NORMAL)
        4 -> Typeface.create("cursive", Typeface.NORMAL)
        else -> Typeface.DEFAULT
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) { downX = ev.x; downY = ev.y }
        val dx = ev.x - downX
        if (!moving && ev.action == MotionEvent.ACTION_UP &&
            Math.abs(dx) > dp(100) && Math.abs(dx) > 2 * Math.abs(ev.y - downY)) {
            val key = prefs.getString(if (dx > 0) "swipeR" else "swipeL", null)
            val app = apps.find { it.key == key }
            if (app != null) {
                ev.action = MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(ev)
                open(app)
                return true
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun backup() {
        val all = JSONObject()
        for ((key, v) in prefs.all) {
            val entry = JSONArray()
            when (v) {
                is Int -> entry.put("i").put(v)
                is Float -> entry.put("f").put(v.toDouble())
                is Boolean -> entry.put("b").put(v)
                is String -> entry.put("s").put(v)
                is Set<*> -> entry.put("set").put(JSONArray(v))
            }
            all.put(key, entry)
        }
        val board = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        board.setPrimaryClip(ClipData.newPlainText("launcher", all.toString()))
        Toast.makeText(this, "انتسخت. الصقها في الملاحظات واحفظها", Toast.LENGTH_LONG).show()
    }

    private fun restore() {
        val input = EditText(this).apply { hint = "الصق الإعدادات هنا" }
        AlertDialog.Builder(this).setView(input).setPositiveButton("استرجاع") { _, _ ->
            runCatching {
                val all = JSONObject(input.text.toString())
                val e = prefs.edit()
                for (key in all.keys()) {
                    val a = all.getJSONArray(key)
                    when (a.getString(0)) {
                        "i" -> e.putInt(key, a.getInt(1))
                        "f" -> e.putFloat(key, a.getDouble(1).toFloat())
                        "b" -> e.putBoolean(key, a.getBoolean(1))
                        "s" -> e.putString(key, a.getString(1))
                        "set" -> {
                            val list = a.getJSONArray(1)
                            e.putStringSet(key, (0 until list.length()).map { list.getString(it) }.toSet())
                        }
                    }
                }
                e.apply()
                refresh()
            }.onFailure { Toast.makeText(this, "النص غير صحيح", Toast.LENGTH_SHORT).show() }
        }.show()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        screen = FrameLayout(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            fitsSystemWindows = true
            setBackgroundColor(bgColor())
        }
        val style = num("clock", 0)
        val size = num("clockSize", 52)
        val color = num("color", Color.WHITE)
        header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setOnClickListener {
                runCatching { startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
            }
            setOnLongClickListener { moveClock(); true }
        }
        if (style == 1 || style == 2) {
            header.addView(Dial(color), LinearLayout.LayoutParams(dp(size * 2), dp(size * 2)))
        }
        if (style == 0 || style == 2) header.addView(TextClock(this).apply {
            format12Hour = "h:mm"
            format24Hour = "HH:mm"
            textSize = size.toFloat()
            typeface = font()
            setTextColor(color)
        })
        header.addView(TextClock(this).apply {
            format12Hour = "EEEE d MMMM"
            format24Hour = "EEEE d MMMM"
            typeface = font()
            setTextColor(color)
        })

        val body = LinearLayout(this).apply { setPadding(0, dp(num("top", 160)), 0, 0) }
        list = GridView(this).apply {
            numColumns = num("cols", 1)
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
                    if (letters[i] == "⚙") {
                        if (e.action == MotionEvent.ACTION_DOWN) settings()
                    } else if (letters[i] != filter) show(letters[i])
                }
                true
            }
        }
        body.addView(list, LinearLayout.LayoutParams(0, -1, 1f))
        val side = num("side", 0)
        if (side != 2) body.addView(strip, if (side == 1) 0 else 1, LinearLayout.LayoutParams(dp(36), -1))
        screen.addView(body, FrameLayout.LayoutParams(-1, -1))
        screen.addView(header, FrameLayout.LayoutParams(-2, -2))
        header.x = prefs.getFloat("x", dp(8).toFloat())
        header.y = prefs.getFloat("y", dp(8).toFloat())
        if (side == 2) screen.addView(text(24f).apply {
            text = "⚙"
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setOnClickListener { settings() }
        }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.RIGHT))
        setContentView(screen)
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
        val all = packageManager.queryIntentActivities(query, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map {
                val id = it.activityInfo.packageName + "/" + it.activityInfo.name
                val name = prefs.getString("name:" + id, null) ?: it.loadLabel(packageManager).toString().trim()
                var c = name.firstOrNull()?.uppercaseChar() ?: '#'
                if (c in "أإآ") c = 'ا'
                App(name, if (c.isLetter()) c.toString() else "#", it)
            }
            .sortedBy { it.name.lowercase() }
        val hidden = prefs.getStringSet("hidden", emptySet())!!
        hiddenApps = all.filter { it.key in hidden }
        apps = all.filter { it.key !in hidden }
        letters = listOf("⚙", "★", "☰") + apps.map { it.letter }.distinct().sorted()
        strip.removeAllViews()
        for (l in letters) strip.addView(text(11f).apply {
            text = l
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        show(filter)
    }

    private fun show(f: String) {
        filter = f
        shown = if (f.startsWith("?")) apps.filter { it.name.contains(f.drop(1), true) }
        else if (gameMode()) apps.filter { isGame(it) } else when (f) {
            "★" -> sortedFavorites().ifEmpty { apps }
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
        typeface = font()
        setTextColor(Color.WHITE)
        setShadowLayer(4f, 0f, 1f, Color.BLACK)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
