package com.rustos.launcher

import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextClock
import android.widget.Toast
import kotlin.concurrent.thread

/** Приложение RustOS: установка лаунчером, библиотека, настройки и логи. */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var dialogs: Dialogs
    private var tab = "home"
    private var step = -1
    private var scroll: ScrollView? = null
    private var shown = ""
    private var server = listOf<LibraryItem>()
    private var libraryNote = "Встроенный каталог"

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        prefs = Prefs(this)
        Edge.apply(this)
        dialogs = Dialogs(this, prefs, { render() }, { render() })
        tab = state?.getString("tab") ?: "home"
        step = state?.getInt("step", -1)
            ?: if (intent.getBooleanExtra("fromBoot", false) && !prefs.onboarded) 0 else -1
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("tab", tab)
        out.putInt("step", step)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("fromBoot", false) && !prefs.onboarded) step = 0
    }

    override fun onResume() {
        super.onResume()
        if (!Motion.bootIfChosen(this, prefs)) render()
    }

    private fun isDefault() = Motion.isDefault(this)

    private fun install() {
        Journal.add("Запрос на установку главным экраном")
        dialogs.defaultLauncher()
    }

    private fun goHome() = startActivity(Intent(this, MainActivity::class.java))

    private fun params(width: Int = -1, top: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(width, -2).apply { topMargin = dp(top); bottomMargin = dp(bottom) }

    private fun title(text: String, size: Float = 17f) = Ui.text(this, text, size, bold = true)
    private fun note(text: String) = Ui.text(this, text, 12f, Ui.MUTED)

    private fun card(padding: Int = 18) = Ui.column(this).apply {
        val color = Ui.card(prefs.theme)
        background = Ui.shape(context, if (prefs.glass) (color and 0xFFFFFF) or (0xA6 shl 24) else color, prefs.radius)
        setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
        clipToOutline = true
    }

    private fun render() {
        if (step >= 0) return onboarding()
        val position = scroll?.takeIf { it.tag == tab }?.scrollY ?: 0
        val theme = prefs.theme
        val root = Ui.column(this)
        Edge.pad(root, bottom = false)

        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(14), dp(12), dp(8))
        }
        header.addView(title(if (Ui.isDev(this)) "RustOS Dev" else "RustOS", 30f), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_gear)
            contentDescription = "Настройки"
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { tab = "settings"; render() }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        root.addView(header)

        val page = Ui.column(this).apply { setPadding(dp(14), dp(4), dp(14), dp(20)) }
        when (tab) {
            "library" -> library(page)
            "settings" -> settings(page)
            "logs" -> logs(page)
            else -> home(page)
        }
        val view = ScrollView(this).apply { tag = tab; addView(page) }
        scroll = view
        root.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(navigation().also { Edge.pad(it, top = false) })
        val frame = FrameLayout(this).apply {
            background = Backdrop.plain(prefs)
            addView(root)
        }
        setContentView(frame)
        view.post { view.scrollTo(0, position) }
        if (shown != tab && prefs.animations)
            for (i in 0 until page.childCount) Motion.appear(page.getChildAt(i), minOf(i, 6) * 45L)
        shown = tab
    }

    private fun navigation() = LinearLayout(this).apply {
        setBackgroundColor(Ui.NAV)
        setPadding(dp(6), dp(10), dp(6), dp(10))
        val items = mutableListOf(
            Triple("home", "Главная", R.drawable.ic_home),
            Triple("library", "Библиотека", R.drawable.ic_grid),
            Triple("settings", "Настройки", R.drawable.ic_tune)
        )
        if (Ui.isDev(context)) items += Triple("logs", "Логи", R.drawable.ic_log)
        items.forEach { (id, name, icon) ->
            val selected = id == tab
            val item = Ui.column(context).apply {
                gravity = Gravity.CENTER
                setOnClickListener { tab = id; render() }
            }
            item.addView(ImageView(context).apply {
                setImageResource(icon)
                setPadding(0, dp(4), 0, dp(4))
                if (selected) background = Ui.shape(context, 0xFF33415C.toInt(), 99)
            }, LinearLayout.LayoutParams(dp(60), dp(30)))
            item.addView(Ui.text(context, name, 12f, if (selected) Ui.TEXT else Ui.MUTED), params(-2, 4))
            addView(item, LinearLayout.LayoutParams(0, -2, 1f))
        }
    }

    private fun info(rows: List<Pair<String, String>>) = Ui.column(this).apply {
        addView(View(context).apply { setBackgroundColor(Ui.LINE) },
            LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(16); bottomMargin = dp(10) })
        rows.forEach { (key, value) ->
            addView(LinearLayout(context).apply {
                setPadding(0, dp(3), 0, dp(3))
                addView(Ui.text(context, key, 13f, Ui.MUTED), LinearLayout.LayoutParams(0, -2, 1f))
                addView(Ui.text(context, value, 13f))
            })
        }
    }

    private fun switch(text: String, value: Boolean, set: (Boolean) -> Unit) = Switch(this).apply {
        this.text = text
        textSize = 14f
        typeface = Ui.font(context, 400)
        setTextColor(Ui.TEXT)
        isChecked = value
        thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(Ui.ACCENT, Ui.MUTED))
        setPadding(0, dp(14), 0, 0)
        setOnCheckedChangeListener { view, checked -> set(checked); view.postDelayed({ if (!isDestroyed) render() }, 250) }
    }

    private fun home(page: LinearLayout) {
        val active = isDefault()
        if (active) page.addView(TextClock(this).apply {
            format24Hour = "HH:mm"
            format12Hour = "h:mm"
            textSize = 52f
            gravity = Gravity.CENTER
            typeface = Ui.font(context, 700)
            setTextColor(Ui.TEXT)
        }, params(bottom = 8))

        val status = card()
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_chip)
            setColorFilter(Ui.ACCENT)
            setPadding(dp(11), dp(11), dp(11), dp(11))
            background = Ui.shape(context, Ui.CHIP, 14)
        }, LinearLayout.LayoutParams(dp(46), dp(46)))
        row.addView(Ui.column(this).apply {
            setPadding(dp(12), 0, dp(8), 0)
            addView(title("RustOS"))
            addView(Ui.text(context, if (active) "Установлен" else "Не установлен", 13f,
                if (active) 0xFF7FD6A0.toInt() else Ui.MUTED))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Ui.pill(this, if (active) "Открыть" else "Установить", prefs.theme, true) {
            if (active) goHome() else install()
        })
        status.addView(row)
        status.addView(info(listOf(
            "Главный экран" to if (active) "RustOS" else "Другой лаунчер",
            "AI-модуль" to if (prefs.aiKey.isEmpty()) "Не настроен" else "Активен",
            "База тем" to if (prefs.supabaseUrl.isEmpty()) "Встроенная" else "Supabase"
        )))
        page.addView(status, params(bottom = 12))

        val app = card()
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(title("Приложение"), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(Ui.pill(this, "Сменить лаунчер", prefs.theme, false) { dialogs.homeSettings() })
        app.addView(top)
        app.addView(info(listOf(
            "Версия" to (packageManager.getPackageInfo(packageName, 0).versionName ?: ""),
            "Пакет" to packageName
        )))
        page.addView(app, params(bottom = 12))

        val modules = card()
        modules.addView(title("Модули и компоненты"))
        modules.addView(switch("ИИ-помощник на рабочем столе", prefs.aiButton) { prefs.aiButton = it })
        modules.addView(switch("Все приложения на рабочем столе", prefs.allOnHome) { prefs.allOnHome = it })
        modules.addView(switch("Анимации лаунчера", prefs.animations) { prefs.animations = it })
        modules.addView(switch("Immersive Mode (без строки состояния)", prefs.immersive) { prefs.immersive = it })
        page.addView(modules)
    }

    private fun library(page: LinearLayout) {
        page.addView(note(libraryNote), params(bottom = 10))
        val builtin = Styles.CLOCKS.map { LibraryItem(Styles.title(it), "clock", it) } +
            Styles.THEMES.map { LibraryItem(Styles.title(it), "theme", it) }
        val items = (builtin + server).distinctBy { it.category + it.style }
            .map { own -> server.firstOrNull { it.category == own.category && it.style == own.style } ?: own }
        items.chunked(2).forEach { pair ->
            val line = LinearLayout(this)
            pair.forEachIndexed { index, item ->
                line.addView(preview(item), LinearLayout.LayoutParams(0, -1, 1f).apply { if (index == 1) marginStart = dp(10) })
            }
            if (pair.size == 1) line.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(10) })
            page.addView(line, params(bottom = 10))
        }
        if (prefs.supabaseUrl.isNotEmpty()) page.addView(
            Ui.pill(this, "Синхронизировать библиотеку", prefs.theme, true) { sync() }, params(top = 6))
    }

    private fun preview(item: LibraryItem) = card(12).apply {
        val isClock = item.category == "clock"
        val sample = Ui.text(context, if (isClock) "12:30" else "Aa", 24f, when (item.style) {
            "pixel" -> 0xFFA8C7FA.toInt()
            "neon" -> 0xFF7DF9FF.toInt()
            "matrix" -> 0xFF3DFF7A.toInt()
            else -> Color.WHITE
        }, item.style != "min").apply {
            gravity = Gravity.CENTER
            if (item.style == "matrix") typeface = Typeface.MONOSPACE
            background = if (isClock) Ui.shape(context, Color.BLACK, 12) else Ui.gradient(context, item.style, 12)
        }
        addView(sample, LinearLayout.LayoutParams(-1, dp(78)))
        addView(Ui.text(context, item.name, 13f, bold = true), params(top = 8))
        addView(note(if (isClock) "Циферблат" else "Тема"), params(bottom = 8))
        val applied = if (isClock) prefs.clock == item.style else prefs.theme == item.style && prefs.wall.isEmpty()
        addView(Ui.pill(context, if (applied) "Применено" else "Применить", prefs.theme, applied) {
            if (isClock) prefs.clock = item.style
            else { prefs.wall = ""; prefs.theme = item.style; prefs.glass = item.style == "glass" }
            Journal.add("Применено: ${item.name}")
            render()
        })
    }

    private fun sync() {
        val url = prefs.supabaseUrl
        val key = prefs.supabaseKey
        if (!url.startsWith("https://") || key.isEmpty()) {
            Toast.makeText(this, "Укажите адрес и ключ Supabase", Toast.LENGTH_SHORT).show()
            return
        }
        libraryNote = "Загрузка…"
        render()
        thread {
            val result = runCatching { Net.themes(url, key) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess {
                    server = it
                    libraryNote = if (it.isEmpty()) "Таблица пуста, показан встроенный каталог" else "Каталог из Supabase"
                }.onFailure { libraryNote = "Ошибка Supabase, показан встроенный каталог: ${Net.describe(it)}" }
                Journal.add(libraryNote)
                render()
            }
        }
    }

    private fun group(page: LinearLayout, name: String, rows: List<View>) {
        val card = card(0)
        card.addView(title(name).apply { setPadding(dp(18), dp(16), dp(18), dp(4)) })
        rows.forEach { card.addView(it) }
        page.addView(card, params(bottom = 12))
    }

    private fun row(name: String, value: String, action: () -> Unit) = Ui.row(this, name, value, action)

    private fun slider(name: String, min: Int, max: Int, value: Int, set: (Int) -> Unit) = Ui.column(this).apply {
        setPadding(dp(18), dp(8), dp(18), dp(14))
        addView(Ui.text(context, "$name: $value", 15f))
        addView(SeekBar(context).apply {
            this.max = max - min
            progress = value - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, p: Int, user: Boolean) {}
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) { set(bar.progress + min); render() }
            })
        })
    }

    private fun settings(page: LinearLayout) {
        val dev = Ui.isDev(this)
        val ai = mutableListOf<View>()
        if (dev) ai += row("Провайдер", "Заполнить адрес и модель") {
            dialogs.pick("Провайдер", PRESETS.map { it.first }) {
                prefs.aiUrl = PRESETS[it].second
                prefs.aiModel = PRESETS[it].third
                prefs.aiKey = ""
                render()
            }
        }
        if (dev) ai += row("Адрес API", prefs.aiUrl) {
            dialogs.edit("Адрес API (https)", prefs.aiUrl) {
                if (it.startsWith("https://")) prefs.aiUrl = it
                else Toast.makeText(this, "Нужен адрес с https://", Toast.LENGTH_SHORT).show()
                render()
            }
        }
        if (dev) ai += row("Название модели", prefs.aiModel) {
            dialogs.edit("Название модели", prefs.aiModel) { if (it.isNotEmpty()) prefs.aiModel = it; render() }
        }
        ai += row(if (dev) "API Key" else "Ключ RouterAI", if (prefs.aiKey.isEmpty()) "Не задан" else "Сохранён") { dialogs.aiKey() }
        if (dev) ai += row("Системный промт", prefs.prompt) {
            dialogs.edit("Системный промт", prefs.prompt) { prefs.prompt = it; render() }
        }
        ai += row("Открыть чат", "Проверить, что ИИ отвечает") { dialogs.chat() }
        group(page, "ИИ-помощник", ai)

        if (dev) group(page, "Supabase", listOf(
            row("Подключение", prefs.supabaseUrl.ifEmpty { "Project URL и ключ" }) { dialogs.supabase() },
            row("Синхронизировать библиотеку", "") { tab = "library"; sync() }
        ))

        group(page, "Интерфейс", listOf(
            row("Колонки", "${prefs.columns}") { dialogs.columns() },
            row("Размер значков", "${prefs.iconSize} dp") { dialogs.iconSize() },
            row("Набор иконок", if (prefs.pack.isEmpty()) "Стандартные"
                else IconPack.installed(this).firstOrNull { it.first == prefs.pack }?.second ?: "Набор удалён") { dialogs.iconPacks() },
            row("Обои", prefs.wall.ifEmpty { if (prefs.systemWall) "Обои телефона" else "Фон темы" }) { dialogs.wallpapers() },
            slider("Скругление углов", 8, 28, prefs.radius) { prefs.radius = it },
            row("Стеклянные карточки", if (prefs.glass) "Включены" else "Выключены") { prefs.glass = !prefs.glass; render() },
            row("Пройти настройку заново", "") { step = 0; render() }
        ))
        if (dev) group(page, "Отладка", listOf(
            row("Диагностика", "Версия, устройство, настройки") { dialogs.diagnostics() },
            row("Повторить анимацию загрузки", "") { startActivity(Intent(this, BootActivity::class.java)) }
        ))
    }

    private fun logs(page: LinearLayout) {
        val card = card()
        card.addView(title("Логи"))
        card.addView(Ui.text(this, Journal.text(), 12f, 0xFFB8C7D9.toInt()).apply {
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }, params(top = 10))
        page.addView(card)
    }

    private fun onboarding() {
        val theme = prefs.theme
        val box = Ui.column(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(24), dp(32), dp(24), dp(32)) }
        fun heading(text: String) = box.addView(title(text, 32f), params(bottom = 12))
        fun option(text: String, selected: Boolean, action: () -> Unit) = box.addView(Ui.text(this, text, 15f).apply {
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = Ui.shape(context, if (selected) 0x228E75FF else 0, 18)
                .apply { setStroke(dp(2), if (selected) 0xFF8E75FF.toInt() else Ui.LINE) }
            setOnClickListener { action(); render() }
        }, params(top = 10))
        fun next(text: String) = box.addView(Ui.pill(this, text, theme, true) {
            if (step < 2) { step++; render() }
            else {
                step = -1
                prefs.onboarded = true
                Journal.add("Первая настройка завершена")
                render()
                if (isDefault()) goHome()
            }
        }, params(top = 24))

        when (step) {
            0 -> {
                heading("Добро пожаловать в")
                box.addView(title("RustOS", 44f).apply { Ui.paintGradient(this, theme) }, params(-2))
                box.addView(note("Быстрый интерфейс без лишнего хлама. Настройка займёт минуту."), params(top = 8))
                next("Начать настройку")
            }
            1 -> {
                heading("Как вызывать ИИ?")
                option("Кнопка на рабочем столе", prefs.aiButton) { prefs.aiButton = true }
                option("Только из приложения RustOS", !prefs.aiButton) { prefs.aiButton = false }
                next("Далее")
            }
            else -> {
                heading("Часы и тема")
                listOf(
                    Triple("Pixel + Gemini Glass", "pixel", "glass"), Triple("Неон + Cyber Blue", "neon", "cyber"),
                    Triple("Матрица + Retro Terminal", "matrix", "retro"), Triple("Минимализм + AMOLED Black", "min", "amoled")
                ).forEach { (name, clock, style) ->
                    option(name, prefs.clock == clock && prefs.theme == style) {
                        prefs.clock = clock; prefs.theme = style; prefs.wall = ""; prefs.glass = style == "glass"
                    }
                }
                next("Завершить")
            }
        }
        if (shown != "step$step" && prefs.animations)
            for (i in 0 until box.childCount) Motion.appear(box.getChildAt(i), i * 60L, 400)
        shown = "step$step"
        setContentView(ScrollView(this).apply {
            background = Backdrop.plain(prefs)
            isFillViewport = true
            clipToPadding = false
            Edge.pad(this)
            addView(box)
        })
    }

    private companion object {
        val PRESETS = listOf(
            Triple("RouterAI", Net.AI_URL, Net.AI_MODEL),
            Triple("OpenAI", "https://api.openai.com/v1/chat/completions", "gpt-4o-mini"),
            Triple("DeepSeek", "https://api.deepseek.com/v1/chat/completions", "deepseek-chat"),
            Triple("Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions", "gemini-2.5-flash"),
            Triple("OpenRouter", "https://openrouter.ai/api/v1/chat/completions", "openai/gpt-4o-mini")
        )
    }
}
