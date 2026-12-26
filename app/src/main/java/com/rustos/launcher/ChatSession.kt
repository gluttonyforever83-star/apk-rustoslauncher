package com.rustos.launcher

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

/** Состояние чата живёт вне Activity: закрытие окна не теряет ответ и не даёт отправить дважды. */
object ChatSession {
    var busy = false
        private set
    var failed: String? = null
        private set
    var error: String? = null
        private set
    private var pending: String? = null
    var listener: (() -> Unit)? = null
    private val main by lazy { Handler(Looper.getMainLooper()) }

    private fun history(prefs: Prefs): List<JSONObject> = runCatching {
        val a = JSONArray(prefs.chat)
        (0 until a.length()).map { a.getJSONObject(it) }
    }.getOrDefault(emptyList())

    private fun message(role: String, content: String) = JSONObject().put("role", role).put("content", content)

    fun transcript(prefs: Prefs): String {
        val lines = history(prefs).map {
            (if (it.optString("role") == "user") "Вы: " else "ИИ: ") + it.optString("content")
        }.toMutableList()
        pending?.let { lines += "Вы: $it"; lines += "ИИ печатает…" }
        failed?.let { lines += "Вы: $it"; lines += "Ошибка: $error" }
        return lines.joinToString("\n\n")
    }

    fun send(prefs: Prefs, question: String): Boolean {
        if (busy) return false
        busy = true
        pending = question
        failed = null
        val key = prefs.aiKey
        val url = prefs.aiUrl
        val model = prefs.aiModel
        val system = listOfNotNull(prefs.prompt.takeIf { it.isNotBlank() }?.let { message("system", it) })
        val request = JSONArray(system + history(prefs).takeLast(10) + message("user", question))
        listener?.invoke()
        thread {
            val result = runCatching { Net.chat(key, request, url, model) }
            main.post {
                result.onSuccess {
                    val all = history(prefs) + message("user", question) + message("assistant", it)
                    prefs.chat = JSONArray(all.takeLast(40)).toString()
                }.onFailure {
                    failed = question
                    error = Net.describe(it)
                    Journal.add("Ошибка ИИ: $error")
                }
                pending = null
                busy = false
                listener?.invoke()
            }
        }
        return true
    }

    fun clear(prefs: Prefs) {
        if (busy) return
        prefs.chat = "[]"
        failed = null
        listener?.invoke()
    }
}
