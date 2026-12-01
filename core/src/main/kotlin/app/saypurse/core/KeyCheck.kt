package app.saypurse.core

import okhttp3.Request
import java.io.IOException

/**
 * Checks a Gemini or Groq key by listing models: it proves the key works without using up
 * any of the free daily requests. Returns null when the key works, or the problem.
 */
fun checkGeminiKey(key: String): String? =
    checkKey(Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models").header("x-goog-api-key", key.trim()))

fun checkGroqKey(key: String): String? =
    checkKey(Request.Builder().url("https://api.groq.com/openai/v1/models").header("Authorization", "Bearer ${key.trim()}"))

private fun checkKey(builder: Request.Builder): String? = try {
    http.newCall(builder.header("User-Agent", USER_AGENT).get().build()).execute().use { resp ->
        if (resp.isSuccessful) null else apiError(resp.body?.string().orEmpty()) ?: "HTTP ${resp.code}"
    }
} catch (e: IOException) {
    "No connection: ${e.message}"
}
