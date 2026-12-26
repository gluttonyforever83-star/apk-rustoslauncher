package com.rustos.launcher

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

class LibraryItem(val name: String, val category: String, val style: String)

/** Блокирующие запросы: вызывать только из фонового потока. */
object Net {
    const val AI_URL = "https://routerai.ru/api/v1/chat/completions"
    const val AI_MODEL = "deepseek/deepseek-v4.1-flash-1214"

    fun themes(baseUrl: String, key: String): List<LibraryItem> {
        val headers = mutableMapOf("apikey" to key, "Accept" to "application/json")
        // Старые anon-ключи являются JWT; новые sb_publishable_ в Authorization не передаются
        if (key.startsWith("eyJ")) headers["Authorization"] = "Bearer $key"
        val text = request(
            "$baseUrl/rest/v1/themes_library?select=name,category,style" +
                "&status=eq.approved&category=in.(theme,clock)&limit=50", headers, null
        )
        val rows = JSONArray(text)
        return (0 until rows.length()).mapNotNull { i ->
            val row = rows.optJSONObject(i) ?: return@mapNotNull null
            val category = row.optString("category")
            val style = row.optString("style")
            val known = when (category) {
                "theme" -> style in Styles.THEMES
                "clock" -> style in Styles.CLOCKS
                else -> false
            }
            if (known) LibraryItem(row.optString("name", style), category, style) else null
        }
    }

    fun chat(key: String, messages: JSONArray, url: String, model: String): String {
        val body = JSONObject().put("model", model).put("messages", messages)
        val text = request(
            url,
            mapOf("Authorization" to "Bearer $key", "Content-Type" to "application/json"),
            body.toString()
        )
        val message = JSONObject(text).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
        val content = if (message == null || message.isNull("content")) "" else message.optString("content")
        if (content.isBlank()) throw IOException("Сервер вернул пустой ответ")
        return content
    }

    fun describe(e: Throwable) = when (e) {
        is UnknownHostException -> "Нет интернета или неверный адрес сервера"
        is SocketTimeoutException -> "Сервер не ответил вовремя"
        is org.json.JSONException -> "Сервер вернул некорректный JSON"
        else -> e.message ?: e.javaClass.simpleName
    }

    private fun request(url: String, headers: Map<String, String>, body: String?): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15000
            c.readTimeout = if (body == null) 15000 else 90000
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            if (code !in 200..299) {
                val detail = c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty().take(200)
                throw IOException("HTTP $code $detail".trim())
            }
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}

object Styles {
    val THEMES = listOf("glass", "amoled", "cyber", "retro")
    val CLOCKS = listOf("pixel", "min", "neon", "matrix")

    fun title(id: String) = when (id) {
        "glass" -> "Стекло"
        "amoled" -> "AMOLED"
        "cyber" -> "Кибер"
        "retro" -> "Ретро"
        "pixel" -> "Крупные"
        "min" -> "Тонкие"
        "neon" -> "Неон"
        "matrix" -> "Матрица"
        else -> id
    }
}
