package com.rustos.launcher

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.drawable.ColorDrawable
import android.view.Window
import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlin.concurrent.thread

class Dialogs(
    private val activity: Activity,
    private val prefs: Prefs,
    private val refresh: () -> Unit,
    private val reloadApps: () -> Unit
) {
    /** Меню в виде шторки снизу. */
    fun pick(title: String, items: List<String>, action: (Int) -> Unit) {
        if (items.isEmpty()) return
        val sheet = Dialog(activity)
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val list = Ui.column(activity)
        items.forEachIndexed { i, item -> list.addView(Ui.row(activity, item, "") { sheet.dismiss(); action(i) }) }
        val box = Ui.column(activity).apply {
            background = Ui.shape(context, Ui.card(prefs.theme), prefs.radius)
            setPadding(0, activity.dp(8), 0, activity.dp(8))
            addView(Ui.text(context, title, 18f, Ui.ACCENT, true).apply {
                setPadding(activity.dp(18), activity.dp(12), activity.dp(18), activity.dp(8))
            })
            addView(ScrollView(context).apply { addView(list) }, LinearLayout.LayoutParams(-1, -2, 1f))
        }
        sheet.setContentView(box)
        sheet.window?.apply {
            setBackgroundDrawable(ColorDrawable(0))
            decorView.setPadding(activity.dp(8), 0, activity.dp(8), activity.dp(8))
            setGravity(Gravity.BOTTOM)
            setWindowAnimations(R.style.Sheet)
        }
        sheet.show()
        sheet.window?.setLayout(-1, -2)
    }

    private fun <T> choose(title: String, values: List<T>, current: T, label: (T) -> String, set: (T) -> Unit) =
        pick(title, values.map { (if (it == current) "✓ " else "") + label(it) }) { set(values[it]); refresh() }

    fun columns() = choose("Колонки", listOf(3, 4, 5, 6), prefs.columns, { "$it" }) { prefs.columns = it }
    fun iconSize() = choose("Размер значков", listOf(44, 52, 60), prefs.iconSize, { "$it dp" }) { prefs.iconSize = it }
    fun theme() = choose("Тема", Styles.THEMES, prefs.theme, Styles::title) { prefs.wall = ""; prefs.theme = it }
    fun clock() = choose("Часы", Styles.CLOCKS, prefs.clock, Styles::title) { prefs.clock = it }

    fun homeSettings() {
        runCatching { activity.startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
            .recoverCatching { activity.startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    fun edit(title: String, value: String, save: (String) -> Unit) {
        val input = field(title, value)
        AlertDialog.Builder(activity).setTitle(title).setView(input)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить") { _, _ -> save(input.text.toString().trim()) }.show()
    }

    fun diagnostics() {
        val info = "Версия: " + activity.packageManager.getPackageInfo(activity.packageName, 0).versionName +
            "\nПакет: ${activity.packageName}\nAndroid ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})" +
            "\nУстройство: ${Build.MANUFACTURER} ${Build.MODEL}" +
            "\nНа столе: ${prefs.ids("home").size}, в доке: ${prefs.ids("dock").size}, скрыто: ${prefs.ids("hidden").size}" +
            "\nНабор иконок: ${prefs.pack.ifEmpty { "стандартный" }}" +
            "\nПоследняя ошибка чата: ${ChatSession.error ?: "нет"}"
        AlertDialog.Builder(activity).setTitle("Диагностика").setMessage(info)
            .setNeutralButton("Копировать") { _, _ ->
                activity.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("RustOS", info))
            }
            .setPositiveButton("Закрыть", null).show()
    }

    private fun toast(text: String) = android.widget.Toast.makeText(activity, text, android.widget.Toast.LENGTH_LONG).show()

    fun wallpapers() {
        val files = Backdrop.list(activity)
        choose("Обои", listOf("system", "") + files, if (prefs.systemWall && prefs.wall.isEmpty()) "system" else prefs.wall,
            { if (it == "system") "Обои телефона" else it.ifEmpty { "Фон темы" } }) {
            prefs.systemWall = it == "system"
            prefs.wall = if (it == "system") "" else it
        }
    }

    private fun field(hintText: String, value: String, type: Int = InputType.TYPE_CLASS_TEXT) =
        EditText(activity).apply { hint = hintText; setSingleLine(); inputType = type; setText(value) }

    private val secret = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

    fun supabase() {
        val url = field("https://проект.supabase.co", prefs.supabaseUrl,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val key = field("Anon / publishable key", prefs.supabaseKey, secret)
        val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; addView(url); addView(key) }
        AlertDialog.Builder(activity).setTitle("Supabase").setView(box)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить") { _, _ ->
                val address = url.text.toString().trim().trimEnd('/').removeSuffix("/rest/v1")
                val token = key.text.toString().trim()
                prefs.supabaseUrl = address
                prefs.supabaseKey = token
                if (!address.startsWith("https://") || token.isEmpty()) toast("Нужны адрес с https:// и ключ")
                else toast("Сохранено")
            }.show()
    }

    fun library() {
        val url = prefs.supabaseUrl
        val key = prefs.supabaseKey
        if (!url.startsWith("https://") || key.isEmpty()) {
            if (Ui.isDev(activity)) supabase() else toast("Библиотека тем не подключена")
            return
        }
        toast("Загрузка библиотеки…")
        thread {
            val result = runCatching { Net.themes(url, key) }
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                result.onSuccess { rows ->
                    if (rows.isEmpty()) toast("В библиотеке нет подходящих тем")
                    else pick("Библиотека", rows.map { it.name }) { i ->
                        val item = rows[i]
                        if (item.category == "theme") { prefs.wall = ""; prefs.theme = item.style }
                        else prefs.clock = item.style
                        refresh()
                    }
                }.onFailure { toast("Ошибка: ${Net.describe(it)}") }
            }
        }
    }

    fun defaultLauncher() {
        if (Build.VERSION.SDK_INT >= 29) {
            val roles = activity.getSystemService(RoleManager::class.java)
            if (roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                activity.startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), 1)
                return
            }
        }
        runCatching { activity.startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
            .recoverCatching { activity.startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    fun aiKey() {
        val key = field("API Key RouterAI", prefs.aiKey, secret)
        AlertDialog.Builder(activity).setTitle("Ключ ИИ").setView(key)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить") { _, _ -> prefs.aiKey = key.text.toString().trim() }
            .show()
    }

    fun iconPacks() {
        val packs = listOf("" to "Стандартные") + IconPack.installed(activity)
        if (packs.size == 1) toast("Совместимые наборы иконок не найдены")
        pick("Набор иконок", packs.map { (if (it.first == prefs.pack) "✓ " else "") + it.second }) { i ->
            prefs.pack = packs[i].first
            reloadApps()
        }
    }

    fun chat() {
        if (prefs.aiKey.isEmpty()) return aiKey()
        val log = android.widget.TextView(activity).apply { textSize = 15f; setTextIsSelectable(true) }
        val scroll = ScrollView(activity).apply { addView(log) }
        val input = EditText(activity).apply { hint = "Сообщение"; maxLines = 4 }
        val send = Button(activity).apply { text = "Отправить" }
        val retry = Button(activity).apply { text = "Повторить" }
        val clear = Button(activity).apply { text = "Очистить" }
        val buttons = LinearLayout(activity).apply {
            gravity = Gravity.END
            listOf(clear, retry, send).forEach { addView(it) }
        }
        val pad = (16 * activity.resources.displayMetrics.density).toInt()
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, 0, pad, 0)
            addView(scroll, LinearLayout.LayoutParams(-1, activity.dp(240)))
            addView(input)
            addView(buttons)
        }
        val render = {
            log.text = ChatSession.transcript(prefs)
            send.isEnabled = !ChatSession.busy
            retry.isEnabled = !ChatSession.busy && ChatSession.failed != null
            clear.isEnabled = !ChatSession.busy
            scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
            Unit
        }
        send.setOnClickListener {
            val question = input.text.toString().trim()
            if (question.isNotEmpty() && ChatSession.send(prefs, question)) input.setText("")
        }
        retry.setOnClickListener { ChatSession.failed?.let { ChatSession.send(prefs, it) } }
        clear.setOnClickListener { ChatSession.clear(prefs) }
        val dialog = AlertDialog.Builder(activity).setTitle("RustOS ИИ").setView(box)
            .setNegativeButton("Закрыть", null).create()
        dialog.setOnDismissListener { if (ChatSession.listener === render) ChatSession.listener = null }
        ChatSession.listener = render
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.show()
        render()
    }
}
