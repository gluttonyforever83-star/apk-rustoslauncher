package com.rustos.launcher

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.format.DateFormat
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var repository: AppRepository
    private lateinit var dialogs: Dialogs
    private var apps = listOf<AppEntry>()
    private var loaded = false
    private var stamp = ""
    private var searchNow = false
    private var drawer = false
    private var tab = "Все"
    private var query = ""
    private var grid: GridView? = null
    private var updateDrawer: (() -> Unit)? = null

    private var pager: Pager? = null
    private var homePage = 0
    private var content: View? = null
    private var unlocked = false
    private val unlockReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            unlocked = true
            zoomIn(1.45f, 550)
        }
    }
    private var battery = -1
    private var batteryView: BatteryLine? = null
    private val batteryReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
            battery = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, 0) * 100 / maxOf(1, scale)
            batteryView?.level = battery
        }
    }
    private var downX = 0f
    private var downY = 0f
    private var swipeAllowed = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        prefs = Prefs(this)
        Edge.apply(this, prefs.immersive)
        registerReceiver(batteryReceiver, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        dialogs = Dialogs(this, prefs, { render() }, { repository.load(prefs.pack) })
        drawer = state?.getBoolean("drawer") ?: false
        tab = state?.getString("tab") ?: "Все"
        query = state?.getString("query") ?: ""
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        repository = AppRepository(this) {
            apps = it
            loaded = true
            forgetRemoved()
            if (drawer) updateDrawer?.invoke() else render()
        }
        registerReceiver(unlockReceiver, android.content.IntentFilter(Intent.ACTION_USER_PRESENT))
        render(intent.getBooleanExtra("fromBoot", false))
        repository.load(prefs.pack)
    }

    override fun onResume() {
        super.onResume()
        if (Motion.bootIfChosen(this, prefs)) return
        // настройки могли измениться в SettingsActivity
        if (prefs.stamp() != stamp) {
            render()
            repository.load(prefs.pack)
        }
    }

    private var left = false

    override fun onStop() {
        super.onStop()
        left = true
    }

    override fun onStart() {
        super.onStart()
        // возврат из приложения: значки мягко «садятся» на место
        if (left && !unlocked) zoomIn(1.08f, 300)
        left = false
        unlocked = false
    }

    private fun zoomIn(from: Float, time: Long) {
        val view = content ?: return
        if (!prefs.animations) return
        view.animate().cancel()
        view.translationY = 0f
        view.scaleX = from
        view.scaleY = from
        view.alpha = 0f
        view.animate().scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(0).setDuration(time)
            .setInterpolator(Motion.ease()).start()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) Edge.flags(this, prefs.immersive)
    }

    override fun onDestroy() {
        unregisterReceiver(unlockReceiver)
        unregisterReceiver(batteryReceiver)
        repository.close()
        super.onDestroy()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putBoolean("drawer", drawer)
        out.putString("tab", tab)
        out.putString("query", query)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        render()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent?.getBooleanExtra("fromBoot", false) == true) {
            drawer = false
            render(true)
        } else if (drawer) closeDrawer()
        else pager?.snapTo(0)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Лаунчер не должен закрываться кнопкой «Назад»
        if (drawer) closeDrawer()
    }

    /** Удалённые приложения не должны занимать места в доке. Скрытые не трогаем. */
    private fun forgetRemoved() {
        val installed = apps.map { it.id }.toSet()
        if (installed.isEmpty()) return
        for (list in listOf("home", "dock")) {
            val saved = prefs.ids(list)
            val kept = saved.filter { id ->
                // рабочий профиль и приложения на недоступном носителе сохраняем
                id in installed || '#' in id || isInstalled(id.substringBefore('/'))
            }
            if (kept.size != saved.size) prefs.save(list, kept)
        }
    }

    private fun isInstalled(pkg: String) = runCatching {
        @Suppress("DEPRECATION")
        packageManager.getApplicationInfo(pkg, android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES)
            .flags and android.content.pm.ApplicationInfo.FLAG_INSTALLED != 0
    }.getOrDefault(false)

    private fun openDrawer() {
        drawer = true
        query = ""
        render(true)
    }

    private fun closeDrawer() {
        hideKeyboard()
        drawer = false
        query = ""
        render(true)
    }

    private fun hideKeyboard() {
        val focus = currentFocus ?: return
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(focus.windowToken, 0)
        focus.clearFocus()
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                // свайп считается жестом, только если списку некуда прокручиваться в эту сторону
                swipeAllowed = grid?.canScrollVertically(if (drawer) -1 else 1) != true
            }
            MotionEvent.ACTION_POINTER_DOWN -> swipeAllowed = false
            MotionEvent.ACTION_UP -> {
                val dx = e.x - downX
                val dy = e.y - downY
                val direction = RustCore.gestureDirection(dx, dy, dp(100).toFloat())
                val expectedDirection = if (drawer) 4 else 3 // close drawer: down; open drawer: up
                if (swipeAllowed && direction == expectedDirection && e.eventTime - e.downTime < 700) {
                    val cancel = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                    if (drawer) closeDrawer() else openDrawer()
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(e)
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun render(animate: Boolean = false) {
        stamp = prefs.stamp()
        Edge.flags(this, prefs.immersive)
        grid = null
        pager = null
        updateDrawer = null
        val root = column().apply {
            setPadding(dp(12), dp(16), dp(12), dp(12))
            fitsSystemWindows = false
        }
        if (drawer) buildDrawer(root) else buildHome(root)
        // отступы под системные панели добавляет внешний контейнер, фон рисуется под всем
        val system = prefs.systemWall && prefs.wall.isEmpty()
        val frame = FrameLayout(this).apply {
            background = if (system) android.graphics.drawable.ColorDrawable(if (drawer) 0x99000000.toInt() else 0)
                else Backdrop.get(context, prefs)
            clipChildren = false
            addView(root)
        }
        content = root
        Edge.pad(root)
        setContentView(frame)
        if (animate && prefs.animations) {
            root.alpha = 0f
            root.translationY = dp(if (drawer) 48 else -16).toFloat()
            root.animate().alpha(1f).translationY(0f).setDuration(300)
                .setInterpolator(Motion.ease()).withLayer().start()
            // блоки экрана появляются по очереди
            if (!drawer) zoomIn(1.3f, 500)
        }
    }

    private fun landscape() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun openSettings() = startActivity(Intent(this, SettingsActivity::class.java))

    private fun cell(label: Boolean) = AppCell(this, prefs, label, ::launch, ::menu)

    private fun byIds(list: String): List<AppEntry> {
        val byId = apps.associateBy { it.id }
        return prefs.ids(list).mapNotNull { byId[it] }
    }

    /** Приложения на страницах: сначала в сохранённом порядке, потом остальные. */
    private fun homeApps(): List<AppEntry> {
        val saved = byIds("home")
        if (!prefs.allOnHome) return saved
        val taken = (prefs.ids("dock") + prefs.ids("hidden")).toSet()
        val placed = saved.map { it.id }.toSet()
        return (saved + apps.filter { it.id !in placed }).filter { it.id !in taken }
    }

    /** Один раз кладёт в пустой док звонки, сообщения, браузер и камеру. */
    private fun fillDock() {
        if (prefs.dockFilled || apps.isEmpty()) return
        prefs.dockFilled = true
        if (prefs.ids("dock").isNotEmpty()) return
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com")),
            Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        )
        val ids = intents.mapNotNull { intent ->
            val pkg = packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName
            apps.firstOrNull { it.info.componentName.packageName == pkg }?.id
        }.distinct()
        if (ids.isNotEmpty()) prefs.save("dock", ids)
    }

    /** Часы слева, дата и полоса заряда (тот же градиент, что у полосы загрузки). */
    private fun header() = column().apply {
        val style = prefs.clock
        val grad = Ui.grad(prefs.theme)
        fun part(f24: String, f12: String, size: Float, color: Int, gradient: Boolean) = TextClock(context).apply {
            format24Hour = f24
            format12Hour = f12
            textSize = size
            includeFontPadding = false
            setTextColor(color)
            typeface = if (style == "matrix") Typeface.MONOSPACE else Ui.font(context, if (style == "min") 400 else 700)
            if (style == "neon") setShadowLayer(28f, 0f, 0f, 0xFF38BDF8.toInt())
            if (gradient) paint.shader = android.graphics.LinearGradient(
                0f, 0f, paint.measureText("00"), 0f, grad, null, android.graphics.Shader.TileMode.CLAMP
            )
        }
        val color = when (style) {
            "neon" -> 0xFF7DF9FF.toInt()
            "matrix" -> 0xFF3DFF7A.toInt()
            else -> Color.WHITE
        }
        val gradient = style == "pixel" || style == "min"
        val stacked = style == "pixel" && !landscape()
        setPadding(dp(16), dp(20), dp(16), dp(16))
        addView(LinearLayout(context).apply {
            orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            val size = if (landscape()) 34f else if (stacked) 92f else 68f
            addView(part("HH", "h", size, color, false))
            if (!stacked) addView(part("':'", "':'", size, color, false))
            addView(part("mm", "mm", size, color, gradient))
        })
        val pattern = DateFormat.getBestDateTimePattern(resources.configuration.locales[0], "EEEEdMMMM")
        addView(part(pattern, pattern, 16f, Color.WHITE, false).apply { setPadding(0, dp(8), 0, dp(12)) })
        val line = BatteryLine(context, grad)
        line.level = battery
        batteryView = line
        addView(line, LinearLayout.LayoutParams(dp(200), dp(26)))
        setOnClickListener { open(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)) }
    }

    private fun open(intent: Intent) {
        runCatching { startActivity(intent) }
            .onFailure { Toast.makeText(this, "Нет приложения для этого действия", Toast.LENGTH_SHORT).show() }
    }

    /** Стеклянная капсула с градиентной кромкой: поиск и ИИ. */
    private fun searchBar() = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        val edge = Ui.gradient(context, prefs.theme, 99)
        val fill = Ui.shape(context, 0xE6000000.toInt() or (Ui.card(prefs.theme) and 0xFFFFFF), 99)
        background = android.graphics.drawable.LayerDrawable(arrayOf(edge, fill)).apply {
            val width = maxOf(2, dp(1))
            setLayerInset(1, width, width, width, width)
        }
        setPadding(dp(20), dp(5), dp(5), dp(5))
        addView(Ui.text(context, "Поиск приложений", 15f, Ui.MUTED), LinearLayout.LayoutParams(0, -2, 1f))
        if (prefs.aiButton) addView(Ui.text(context, "✦", 20f, Color.WHITE).apply {
            gravity = Gravity.CENTER
            contentDescription = "ИИ-помощник"
            background = Ui.ripple(Ui.gradient(context, prefs.theme, 99))
            setOnClickListener { dialogs.chat() }
        }, LinearLayout.LayoutParams(dp(46), dp(46)))
        setOnClickListener { searchNow = true; openDrawer() }
    }

    private fun buildHome(root: LinearLayout) {
        root.setPadding(0, 0, 0, dp(8))
        root.clipChildren = false
        fillDock()
        val pages = Pager(this)
        val dots = Dots(this, Ui.grad(prefs.theme))
        pages.onPosition = { position ->
            homePage = Math.round(position)
            dots.position = position
            window.decorView.windowToken?.let {
                android.app.WallpaperManager.getInstance(this)
                    .setWallpaperOffsets(it, position / maxOf(1, dots.count - 1), 0.5f)
            }
        }
        pages.onSize = { _, height -> fillPages(pages, dots, height) }
        pager = pages
        root.addView(pages, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(dots, LinearLayout.LayoutParams(-1, dp(28)))
        val dock = LinearLayout(this).apply {
            setPadding(dp(6), dp(4), dp(6), dp(4))
            background = Ui.shape(context, Ui.GLASS, prefs.radius + 10).apply { setStroke(dp(1), 0x40FFFFFF) }
        }
        byIds("dock").take(5).forEach { app ->
            dock.addView(cell(false).apply { bind(app) }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        if (dock.childCount > 0) root.addView(dock, LinearLayout.LayoutParams(-1, -2).apply {
            marginStart = dp(14); marginEnd = dp(14); bottomMargin = dp(4)
        })
    }

    private fun fillPages(pager: Pager, dots: Dots, height: Int) {
        val columns = prefs.columns
        val rowHeight = dp(prefs.iconSize + 46)
        val top = column().apply {
            addView(header())
            if (!landscape()) addView(searchBar(), LinearLayout.LayoutParams(-1, dp(56)).apply {
                marginStart = dp(8); marginEnd = dp(8); bottomMargin = dp(8)
            })
        }
        top.measure(
            View.MeasureSpec.makeMeasureSpec(pager.width - dp(16), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val headerHeight = top.measuredHeight
        val full = maxOf(1, height / rowHeight)
        val first = maxOf(1, (height - headerHeight) / rowHeight)
        val list = homeApps()
        val firstCapacity = first * columns
        val groups = mutableListOf(list.take(firstCapacity))
        val remaining = list.drop(firstCapacity)
        val extraPages = if (remaining.isEmpty()) 0 else RustCore.pageCount(remaining.size, columns, full)
        repeat(extraPages) { pageIndex ->
            val start = pageIndex * full * columns
            val end = minOf(remaining.size, start + full * columns)
            groups.add(remaining.subList(start, end))
        }

        val views = groups.mapIndexed { index, group ->
            column().apply {
                setPadding(dp(8), 0, dp(8), 0)
                setOnLongClickListener { openSettings(); true }
                if (index == 0) {
                    addView(top)
                    addView(View(context), LinearLayout.LayoutParams(1, 0, 1f))
                }
                group.chunked(columns).forEach { apps ->
                    val row = LinearLayout(context)
                    apps.forEach { app ->
                        row.addView(cell(true).apply { bind(app) }, LinearLayout.LayoutParams(0, -1, 1f))
                    }
                    repeat(columns - apps.size) { row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) }
                    addView(row, LinearLayout.LayoutParams(-1, rowHeight))
                }
            }
        }
        dots.count = views.size
        pager.setPages(views, homePage)
    }

    private fun buildDrawer(root: LinearLayout) {
        val adapter = AppAdapter { cell(true) }
        val list = appGrid(prefs.columns, adapter)
        grid = list
        val empty = label("", 15f).apply { alpha = 0.7f }
        val tabs = LinearLayout(this)
        val names = listOf("Все", "Общение", "Игры", "Медиа", "Другие", "Скрытые")

        fun fill() {
            val hidden = prefs.ids("hidden").toSet()
            val needle = query.trim()
            adapter.items = apps.filter {
                val inTab = if (tab == "Скрытые") it.id in hidden
                    else it.id !in hidden && (tab == "Все" || it.category == tab)
                inTab && it.label.contains(needle, true)
            }
            empty.text = if (!loaded) "Загрузка…" else "Ничего не найдено"
            empty.visibility = if (adapter.items.isEmpty()) View.VISIBLE else View.GONE
            for (i in names.indices) (tabs.getChildAt(i) as? TextView)?.let {
                val selected = names[i] == tab
                it.setTextColor(Color.WHITE)
                it.background = Ui.ripple(if (selected) Ui.gradient(this, prefs.theme, 99) else Ui.shape(this, Ui.GLASS, 99))
                if (selected) it.setShadowLayer(0f, 0f, 0f, 0) else it.setShadowLayer(4f, 0f, 1f, 0x99000000.toInt())
            }
        }

        val search = EditText(this).apply {
            hint = "Найти приложение"
            background = Ui.shape(context, Ui.GLASS, 26)
            setPadding(dp(20), dp(14), dp(20), dp(14))
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setText(query)
            setSelection(text.length)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setOnEditorActionListener { _, _, _ -> hideKeyboard(); true }
        }
        val clear = label("✕", 18f).apply {
            visibility = if (query.isEmpty()) View.INVISIBLE else View.VISIBLE
            setOnClickListener { search.setText("") }
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                query = s.toString()
                clear.visibility = if (query.isEmpty()) View.INVISIBLE else View.VISIBLE
                fill()
                list.setSelection(0)
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        root.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            isFocusableInTouchMode = true
            addView(search, LinearLayout.LayoutParams(0, -2, 1f))
            addView(clear)
        })
        names.forEach { name ->
            tabs.addView(label(name, 14f).apply {
                setPadding(dp(16), dp(10), dp(16), dp(10))
                setOnClickListener { tab = name; fill(); list.setSelection(0) }
            }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8); topMargin = dp(10); bottomMargin = dp(6) })
        }
        root.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabs)
        })
        root.addView(FrameLayout(this).apply {
            addView(list)
            addView(empty, FrameLayout.LayoutParams(-1, -2))
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        list.setOnScrollListener(object : android.widget.AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: android.widget.AbsListView?, state: Int) {
                if (state == android.widget.AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) hideKeyboard()
            }
            override fun onScroll(view: android.widget.AbsListView?, first: Int, visible: Int, total: Int) {}
        })
        updateDrawer = { fill() }
        fill()
        if (searchNow) {
            searchNow = false
            search.requestFocus()
            search.postDelayed({
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(search, 0)
            }, 200)
        }
    }

    private fun launch(app: AppEntry, view: View) {
        val options = if (prefs.animations)
            ActivityOptions.makeScaleUpAnimation(view, 0, 0, view.width, view.height).toBundle() else null
        hideKeyboard()
        runCatching {
            getSystemService(android.content.pm.LauncherApps::class.java)
                .startMainActivity(app.info.componentName, app.info.user, null, options)
        }.onFailure {
            Toast.makeText(this, "Не удалось открыть ${app.label}", Toast.LENGTH_SHORT).show()
            repository.load(prefs.pack)
        }
    }

    private fun menu(app: AppEntry) {
        hideKeyboard()
        val id = app.id
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        fun changed() { if (drawer) updateDrawer?.invoke() else render() }

        if (!prefs.allOnHome) actions += (if (prefs.contains("home", id)) "Убрать с рабочего стола" else "На рабочий стол") to {
            prefs.toggle("home", id); changed()
        }
        actions += (if (prefs.contains("dock", id)) "Убрать из дока" else "В док (до 5)") to {
            if (!prefs.contains("dock", id) && byIds("dock").size >= 5)
                Toast.makeText(this, "В доке уже 5 приложений", Toast.LENGTH_SHORT).show()
            else {
                // записи без видимого приложения не должны занимать места
                if (!prefs.contains("dock", id)) prefs.save("dock", byIds("dock").map { it.id })
                prefs.toggle("dock", id); changed()
            }
        }
        if (!drawer) {
            val visible = apps.map { it.id }.toSet()
            for (list in listOf("home", "dock")) {
                val onPages = list == "home" && prefs.allOnHome && homeApps().any { it.id == id }
                if (!onPages && !prefs.contains(list, id)) continue
                val place = if (list == "home") "на столе" else "в доке"
                actions += "Сдвинуть назад $place" to {
                    if (onPages) prefs.save("home", homeApps().map { it.id })
                    prefs.move(list, id, -1, visible); changed()
                }
                actions += "Сдвинуть вперёд $place" to {
                    if (onPages) prefs.save("home", homeApps().map { it.id })
                    prefs.move(list, id, 1, visible); changed()
                }
            }
        }
        actions += (if (prefs.contains("hidden", id)) "Показать в меню" else "Скрыть из меню") to {
            prefs.toggle("hidden", id); changed()
        }
        actions += "О приложении" to {
            runCatching {
                getSystemService(android.content.pm.LauncherApps::class.java)
                    .startAppDetailsActivity(app.info.componentName, app.info.user, null, null)
            }
            Unit
        }
        dialogs.pick(app.label, actions.map { it.first }) { actions[it].second() }
    }
}
