package com.nikeboss.keyboard

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

/** Запрос к серверу Nova AI. Вызывать не из главного потока. */
object NovaClient {

    const val DEFAULT_URL = "https://novaai.nikeboss.site/api/chat"

    /** Старый адрес, сохранённый в настройках, заменяется на новый. */
    fun address(saved: String?): String =
        if (saved.isNullOrEmpty() || "nikeboss-ai.duckdns.org" in saved) DEFAULT_URL else saved

    fun ask(url: String, token: String, prompt: String): String {
        if (!url.startsWith("https://")) throw IOException("адрес должен начинаться с https://")
        val body = JSONObject()
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
            .put("deep", false)
            .put("web", false)
            .toString().toByteArray(Charsets.UTF_8)

        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 12000
            connection.readTimeout = 60000
            connection.doOutput = true
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.outputStream.use { it.write(body) }
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("Ошибка сервера $code")
            val reply = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                .optString("reply").trim()
            if (reply.isEmpty()) throw IOException("Пустой ответ")
            return reply
        } finally {
            connection.disconnect()
        }
    }
}
