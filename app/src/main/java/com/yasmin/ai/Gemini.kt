package com.yasmin.ai

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object Prefs {
    fun sp(c: Context) = EncryptedSharedPreferences.create(
        c, "yasmin_secure", MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
}

object Net {
    fun call(url: String, headers: Map<String, String> = emptyMap(), body: String? = null): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 60000
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (body != null) {
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val ok = c.responseCode in 200..299
        val text = (if (ok) c.inputStream else c.errorStream).bufferedReader().readText()
        if (!ok) error("HTTP ${c.responseCode}: ${text.take(200)}")
        return text
    }
}

/** AI provider boundary. To add another provider later, create a sibling object with the same functions. */
object Gemini {
    const val BASE = "https://generativelanguage.googleapis.com/v1beta"
    const val PERSONA = "You are Yasmin, a warm, intelligent, expressive female AI assistant. " +
        "Reply in the user's language (English, Hindi, etc.). Keep answers concise and natural for speech."
    const val CODER = " You are also an expert programmer: write correct, complete code in fenced blocks, " +
        "debug carefully, and explain briefly."

    private fun generate(key: String, model: String, contents: JSONArray, sys: String, search: Boolean): String {
        val body = JSONObject().put("contents", contents).put("systemInstruction",
            JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
        if (search) body.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        val r = JSONObject(Net.call("$BASE/models/$model:generateContent", mapOf("x-goog-api-key" to key), body.toString()))
        val parts = r.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            ?: return "I couldn't produce an answer (the response was empty or blocked)."
        return (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }
    }

    /** history: pairs of (role "user"|"yasmin", text). Blocking: call off the main thread. */
    fun chat(key: String, model: String, history: List<Pair<String, String>>, coder: Boolean): String {
        val contents = JSONArray()
        history.takeLast(20).forEach { (role, text) ->
            contents.put(JSONObject().put("role", if (role == "user") "user" else "model")
                .put("parts", JSONArray().put(JSONObject().put("text", text))))
        }
        return generate(key, model, contents, PERSONA + if (coder) CODER else "", false)
    }

    fun ask(key: String, model: String, prompt: String, sys: String = PERSONA, search: Boolean = false): String =
        generate(key, model, JSONArray().put(JSONObject().put("role", "user")
            .put("parts", JSONArray().put(JSONObject().put("text", prompt)))), sys, search)

    /** Doubles as the connectivity test. */
    fun models(key: String): List<String> {
        val arr = JSONObject(Net.call("$BASE/models?pageSize=100", mapOf("x-goog-api-key" to key))).getJSONArray("models")
        return (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { it.optJSONArray("supportedGenerationMethods")?.toString()?.contains("generateContent") == true }
            .map { it.getString("name").removePrefix("models/") }
    }
}
