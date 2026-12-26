package com.rustos.launcher

import android.app.ActivityManager
import android.content.Context
import org.json.JSONArray

/** Все настройки. Имя файла и старые ключи сохранены для совместимости. */
class Prefs(context: Context) {
    private val app = context.applicationContext
    private val p = app.getSharedPreferences("rustos", Context.MODE_PRIVATE)

    private fun str(k: String, d: String) = p.getString(k, d) ?: d
    private fun put(k: String, v: String) = p.edit().putString(k, v).apply()

    var columns: Int get() = p.getInt("cols", 4).coerceIn(3, 6); set(v) = p.edit().putInt("cols", v).apply()
    var iconSize: Int get() = p.getInt("icon", 52); set(v) = p.edit().putInt("icon", v).apply()
    var theme: String get() = str("theme", "glass"); set(v) = put("theme", v)
    var clock: String get() = str("clock", "pixel"); set(v) = put("clock", v)
    var wall: String get() = str("wall", ""); set(v) = put("wall", v)
    var pack: String get() = str("pack", ""); set(v) = put("pack", v)
    var supabaseUrl: String get() = str("url", ""); set(v) = put("url", v)
    var supabaseKey: String get() = str("key", ""); set(v) = put("key", v)
    var aiKey: String get() = str("aiKey", ""); set(v) = put("aiKey", v)
    var aiUrl: String get() = str("aiUrl", Net.AI_URL); set(v) = put("aiUrl", v)
    var aiModel: String get() = str("aiModel", Net.AI_MODEL); set(v) = put("aiModel", v)
    /** Меняется, когда настройки оформления изменили на другом экране. */
    fun stamp() = listOf(columns, iconSize, theme, clock, wall, pack, animations, radius, glass, immersive, aiButton, systemWall, allOnHome).joinToString("|")
    var radius: Int get() = p.getInt("radius", 20); set(v) = p.edit().putInt("radius", v).apply()
    var glass: Boolean get() = p.getBoolean("glass", theme == "glass"); set(v) = p.edit().putBoolean("glass", v).apply()
    var immersive: Boolean get() = p.getBoolean("imm", false); set(v) = p.edit().putBoolean("imm", v).apply()
    var aiButton: Boolean get() = p.getBoolean("aiButton", true); set(v) = p.edit().putBoolean("aiButton", v).apply()
    var onboarded: Boolean get() = p.getBoolean("onboarded", false); set(v) = p.edit().putBoolean("onboarded", v).apply()
    var prompt: String get() = str("prompt", "Ты краткий помощник RustOS."); set(v) = put("prompt", v)
    var booted: Boolean get() = p.getBoolean("booted", false); set(v) = p.edit().putBoolean("booted", v).apply()
    var systemWall: Boolean get() = p.getBoolean("sysWall", true); set(v) = p.edit().putBoolean("sysWall", v).apply()
    var allOnHome: Boolean get() = p.getBoolean("allHome", true); set(v) = p.edit().putBoolean("allHome", v).apply()
    var dockFilled: Boolean get() = p.getBoolean("dockFilled", false); set(v) = p.edit().putBoolean("dockFilled", v).apply()
    var chat: String get() = str("chat", "[]"); set(v) = put("chat", v)
    var animations: Boolean
        get() = p.getBoolean("anim", !app.getSystemService(ActivityManager::class.java).isLowRamDevice)
        set(v) = p.edit().putBoolean("anim", v).apply()

    fun contains(list: String, id: String) = id in ids(list)

    /**
     * Приложения списка ("home", "dock", "hidden") по порядку. Набор строк остаётся
     * прежним, порядок хранится рядом в "<имя>_order".
     */
    fun ids(list: String): List<String> {
        val members = p.getStringSet(list, null).orEmpty()
        val order = runCatching {
            val a = JSONArray(str("${list}_order", "[]"))
            (0 until a.length()).map { a.getString(it) }
        }.getOrDefault(emptyList())
        return order.filter { it in members } + members.filter { it !in order }.sorted()
    }

    fun save(list: String, ids: List<String>) {
        p.edit().putStringSet(list, ids.toSet())
            .putString("${list}_order", JSONArray(ids).toString()).apply()
    }

    fun toggle(list: String, id: String) {
        val current = ids(list)
        save(list, if (id in current) current - id else current + id)
    }

    fun move(list: String, id: String, step: Int, visible: Set<String>) {
        val all = ids(list).toMutableList()
        val shown = all.filter { it in visible }
        val current = shown.indexOf(id)
        if (current < 0) return
        val target = RustCore.moveTarget(current, step, shown.size)
        if (target < 0) return
        val other = shown[target]
        val a = all.indexOf(id)
        val b = all.indexOf(other)
        all[a] = other
        all[b] = id
        save(list, all)
    }
}
