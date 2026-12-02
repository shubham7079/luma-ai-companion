package com.luma.companion.automation

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Talks to the user's private Luma backend. OpenAI credentials stay on that server. */
object AIKnowledgeService {
    private const val PREFS = "luma_ai_config"
    private const val URL_KEY = "backend_url"
    private const val TOKEN_KEY = "backend_access_token"
    private val executor = Executors.newFixedThreadPool(2)

    fun serverUrl(context: Context): String = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(URL_KEY, "")?.trim().orEmpty().trimEnd('/')

    fun saveConfig(context: Context, url: String, token: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(URL_KEY, url.trim().trimEnd('/')).apply()
        if (token.isNotBlank()) SecureValueStore.save(context, TOKEN_KEY, token.trim())
    }

    fun clearToken(context: Context) = SecureValueStore.remove(context, TOKEN_KEY)

    fun isConfigured(context: Context): Boolean = serverUrl(context).isNotBlank() && !SecureValueStore.get(context, TOKEN_KEY).isNullOrBlank()

    fun ask(context: Context, question: String, hindi: Boolean, callback: (Result<String>) -> Unit) {
        executor.execute {
            val result = runCatching {
                val payload = JSONObject().put("question", question).put("language", if (hindi) "hi" else "en")
                post(context, "/api/ask", payload).optString("answer").trim().ifBlank { error("The AI service returned an empty answer.") }
            }
            callback(result)
        }
    }

    fun testConnection(context: Context, callback: (Result<String>) -> Unit) {
        executor.execute {
            callback(runCatching {
                val reply = post(context, "/api/health", JSONObject())
                if (!reply.optBoolean("ready")) error("The backend is running but its OpenAI key isn't configured yet.")
                "Backend connected; an OpenAI key is configured on it. Ask a question to verify the key."
            })
        }
    }

    private fun post(context: Context, path: String, body: JSONObject): JSONObject {
        val base = serverUrl(context)
        val parsedUrl = URL(base)
        val host = parsedUrl.host
        val localIpv4 = host.split('.').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 4 && it.all { part -> part in 0..255 } }
        val isPrivateLan = localIpv4?.let { octets ->
            octets[0] == 10 || (octets[0] == 192 && octets[1] == 168) ||
                (octets[0] == 172 && octets[1] in 16..31)
        } == true
        val localDevelopmentHost = host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2" || isPrivateLan
        require(parsedUrl.protocol.equals("https", true) || (parsedUrl.protocol.equals("http", true) && localDevelopmentHost)) {
            "Enter a secure https:// backend URL (or a local network URL while developing)."
        }
        val token = SecureValueStore.get(context, TOKEN_KEY)?.takeIf(String::isNotBlank)
            ?: error("Save the backend access token in Settings first.")
        val connection = (URL(base + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 12_000
            readTimeout = 35_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
            if (code !in 200..299) error(json.optString("error").ifBlank { "Backend request failed (HTTP $code)." })
            return json
        } finally {
            connection.disconnect()
        }
    }
}
