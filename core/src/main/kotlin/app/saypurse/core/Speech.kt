package app.saypurse.core

import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.Base64

/** Turns a recorded WAV clip into text. */
fun interface Transcriber {
    /** @throws IOException when offline, [ApiException] when the service refuses. */
    fun transcribe(wav: ByteArray): String
}

/** Gemini Flash-Lite: won the Phase 0 voice test (17/17 amounts on the Owner's Bangla). */
class GeminiTranscriber(
    private val apiKey: String,
    private val model: String = "gemini-flash-lite-latest",
) : Transcriber {
    override fun transcribe(wav: ByteArray): String {
        val body = buildJsonObject {
            putJsonArray("contents") {
                add(buildJsonObject {
                    putJsonArray("parts") {
                        add(buildJsonObject { put("text", PROMPT) })
                        add(buildJsonObject {
                            putJsonObject("inline_data") {
                                put("mime_type", "audio/wav")
                                put("data", Base64.getEncoder().encodeToString(wav))
                            }
                        })
                    }
                })
            }
        }.toString()
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .header("x-goog-api-key", apiKey)
            .header("User-Agent", USER_AGENT)
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        val raw = http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw ApiException(resp.code, apiError(text) ?: "HTTP ${resp.code}", text)
            text
        }
        val parts = json.parseToJsonElement(raw).jsonObject["candidates"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray ?: buildJsonArray { }
        return parts.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.content.orEmpty() }.trim()
    }

    companion object {
        const val PROMPT =
            "Transcribe this audio exactly as spoken. The speaker is from Bangladesh and talks about " +
                "money in Bangla, English or a mix. Write Bangla in Bangla script and English words in " +
                "English. Write amounts as digits. Reply with the transcript only. If there is no speech, reply with nothing."
    }
}

/** Groq Whisper large-v3: free fallback. Perfect on English, weaker on Bangla amounts. */
class GroqTranscriber(
    private val apiKey: String,
    private val model: String = "whisper-large-v3",
) : Transcriber {
    override fun transcribe(wav: ByteArray): String {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("model", model)
            .addFormDataPart("response_format", "json")
            .addFormDataPart("file", "utterance.wav", wav.toRequestBody("audio/wav".toMediaType()))
            .build()
        val req = Request.Builder()
            .url("https://api.groq.com/openai/v1/audio/transcriptions")
            .header("Authorization", "Bearer $apiKey")
            // Groq's Cloudflare front rejects some default User-Agents (error 1010).
            .header("User-Agent", USER_AGENT)
            .post(body)
            .build()
        return http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw ApiException(resp.code, apiError(text) ?: "HTTP ${resp.code}", text)
            json.parseToJsonElement(text).jsonObject["text"]?.jsonPrimitive?.content.orEmpty().trim()
        }
    }
}

/** Tries each Transcriber in order; moves on when one refuses (quota, outage), not when offline. */
class FallbackTranscriber(private val chain: List<Transcriber>) : Transcriber {
    override fun transcribe(wav: ByteArray): String {
        var last: Exception? = null
        for (t in chain) {
            try {
                return t.transcribe(wav)
            } catch (e: ApiException) {
                last = e
            }
        }
        throw last ?: IllegalStateException("No speech service set up")
    }
}
