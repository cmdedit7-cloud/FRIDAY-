package com.example.core

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.data.ResponseMode
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.TextPart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

private const val TAG = "DirectGeminiClient"
private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

/**
 * Optional direct Gemini Developer API streaming client used ONLY when the user enters
 * their own Gemini API key in Settings. Uses x-goog-api-key header (never query params).
 */
class DirectGeminiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun streamReply(
        apiKey: String,
        systemInstructionText: String,
        history: List<Content>,
        userPrompt: String,
        mode: ResponseMode,
        onDelta: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val models = when (mode) {
            ResponseMode.TACTICAL, ResponseMode.STANDARD -> listOf("gemini-3.5-flash-lite", "gemini-3.8-flash")
            ResponseMode.BRIEFING -> listOf("gemini-3.8-flash", "gemini-3.5-flash-lite")
        }

        val contentsArray = JSONArray()
        for (item in history) {
            val text = item.parts.filterIsInstance<TextPart>().joinToString("") { it.text }
            if (text.isBlank()) continue
            val role = if (item.role == "model") "model" else "user"
            contentsArray.put(
                JSONObject().apply {
                    put("role", role)
                    put("parts", JSONArray().put(JSONObject().put("text", text)))
                }
            )
        }
        contentsArray.put(
            JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
            }
        )

        val genConfig = JSONObject().apply {
            put("temperature", if (mode == ResponseMode.TACTICAL) 0.25 else 0.4)
            when (mode) {
                ResponseMode.TACTICAL -> put("maxOutputTokens", 160)
                ResponseMode.STANDARD -> put("maxOutputTokens", 320)
                ResponseMode.BRIEFING -> Unit
            }
        }

        val bodyJson = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstructionText)))
            )
            put("contents", contentsArray)
            put("generationConfig", genConfig)
        }

        executeWithFallback(apiKey, models, bodyJson.toString(), onDelta)
    }

    suspend fun streamVisionReply(
        apiKey: String,
        systemInstructionText: String,
        bitmap: Bitmap,
        userPrompt: String,
        onDelta: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val jpegStream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, jpegStream)
        val b64 = Base64.encodeToString(jpegStream.toByteArray(), Base64.NO_WRAP)

        val promptText = userPrompt.trim().ifBlank {
            "Look through the camera right now. If you see a person, greet them warmly; otherwise quickly describe what you see."
        }
        val parts = JSONArray().apply {
            put(
                JSONObject().put(
                    "inline_data",
                    JSONObject().apply {
                        put("mime_type", "image/jpeg")
                        put("data", b64)
                    }
                )
            )
            put(JSONObject().put("text", promptText))
        }
        val bodyJson = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstructionText)))
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", parts)
                    }
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.35)
                    put("maxOutputTokens", 180)
                }
            )
        }

        executeWithFallback(apiKey, listOf("gemini-3.5-flash-lite", "gemini-3.8-flash"), bodyJson.toString(), onDelta)
    }

    private suspend fun executeWithFallback(
        apiKey: String,
        models: List<String>,
        payload: String,
        onDelta: (String) -> Unit
    ): String {
        var lastError: Exception? = null
        for ((index, model) in models.withIndex()) {
            currentCoroutineContext().ensureActive()
            try {
                return streamOnce(apiKey, model, payload, onDelta)
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidKeyException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (index < models.lastIndex) {
                    Log.w(TAG, "Direct API model $model failed (${e.message}); trying fallback")
                }
            }
        }
        throw lastError ?: IllegalStateException("Custom API request failed.")
    }

    private suspend fun streamOnce(
        apiKey: String,
        model: String,
        payload: String,
        onDelta: (String) -> Unit
    ): String {
        val url = "$BASE_URL/$model:streamGenerateContent?alt=sse"
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                val message = parseApiErrorMessage(errBody)
                when (response.code) {
                    400, 401, 403 -> throw InvalidKeyException(
                        "Custom API key rejected (HTTP ${response.code})${if (message.isNotBlank()) ": $message" else ""}. Check or remove it in Settings to use built-in mode."
                    )
                    429 -> throw IllegalStateException(
                        "Your custom API key quota is full (429). Wait a moment or tap 'Use Without Key' in Settings."
                    )
                    else -> throw IllegalStateException(
                        "API error HTTP ${response.code}${if (message.isNotBlank()) ": $message" else ""}"
                    )
                }
            }

            val source = response.body?.source()
                ?: throw IllegalStateException("Empty response stream from custom API key.")
            val accumulated = StringBuilder()

            while (!source.exhausted()) {
                currentCoroutineContext().ensureActive()
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                if (data.isBlank() || data == "[DONE]") continue
                val chunkText = extractTextFromSseJson(data)
                if (chunkText.isNotEmpty()) {
                    accumulated.append(chunkText)
                    onDelta(accumulated.toString())
                }
            }
            return accumulated.toString()
        }
    }

    private fun extractTextFromSseJson(jsonStr: String): String {
        return try {
            val root = JSONObject(jsonStr)
            val candidates = root.optJSONArray("candidates") ?: return ""
            if (candidates.length() == 0) return ""
            val content = candidates.optJSONObject(0)?.optJSONObject("content") ?: return ""
            val parts = content.optJSONArray("parts") ?: return ""
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                val txt = part.optString("text", "")
                if (txt.isNotEmpty()) sb.append(txt)
            }
            sb.toString()
        } catch (_: Exception) {
            ""
        }
    }

    private fun parseApiErrorMessage(raw: String): String {
        return try {
            JSONObject(raw).optJSONObject("error")?.optString("message", "").orEmpty().take(120)
        } catch (_: Exception) {
            raw.take(120)
        }
    }

    class InvalidKeyException(message: String) : IllegalStateException(message)
}
