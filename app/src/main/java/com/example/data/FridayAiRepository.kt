package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.example.core.DirectGeminiClient
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "FridayAiRepo"
private const val TACTICAL_PRIMARY_TIMEOUT_MS = 6_000L
private const val PRIMARY_TIMEOUT_MS = 20_000L
private const val FALLBACK_TIMEOUT_MS = 25_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class FridayAiRepository(
    private val customApiKeyProvider: () -> String? = { null }
) {
    private val directClient = DirectGeminiClient()

    private fun buildSystemPromptText(mode: ResponseMode, language: FridayLanguage): String {
        val brevity = when (mode) {
            ResponseMode.TACTICAL ->
                "INSTANT REPLY: Answer in ONE short, direct sentence (under 16 words). No markdown, no fluff."
            ResponseMode.STANDARD ->
                "Reply concisely in 2 to 3 crisp sentences. Minimal markdown."
            ResponseMode.BRIEFING ->
                "Provide a clear, structured tactical breakdown with practical steps. Be thorough yet crisp and scannable."
        }
        val langRule = if (language == FridayLanguage.AUTO) {
            "Reply in the exact language the user used (English, Hindi, Hinglish, etc.)."
        } else {
            "Reply fluently in ${language.displayName} (${language.nativeName})."
        }
        val actionBlock = if (mode == ResponseMode.TACTICAL) {
            "Phone action tag if clearly requested (before [[LANG:...]]): [[ACTION:TORCH|ON/OFF/TOGGLE]], [[ACTION:TIMER|<sec>|<label>]], [[ACTION:ALARM|<hr>|<min>|<label>]], [[ACTION:SEARCH|<q>]], [[ACTION:MAPS|<place>]], [[ACTION:DIAL|<num>]], [[ACTION:SMS|<num>|<msg>]], [[ACTION:CAMERA]], [[ACTION:WIFI]], [[ACTION:BLUETOOTH]], [[ACTION:SETTINGS]], [[ACTION:DIAGNOSTICS]], [[ACTION:CALENDAR|<title>]], [[ACTION:APP|<name>]], [[ACTION:URL|<url>]]."
        } else {
            """
            If the user asks in ANY language to perform an action on their Android phone, also append ONE exact tag before [[LANG:...]] (never mention the tag format to the user):
            - Flashlight: [[ACTION:TORCH|ON]] or [[ACTION:TORCH|OFF]] or [[ACTION:TORCH|TOGGLE]]
            - Timer (seconds): [[ACTION:TIMER|<seconds>|<label>]]
            - Alarm (24h): [[ACTION:ALARM|<hour>|<minute>|<label>]]
            - Web Search: [[ACTION:SEARCH|<query>]]
            - Maps / Directions: [[ACTION:MAPS|<place>]]
            - Dial Phone: [[ACTION:DIAL|<number>]]
            - SMS Draft: [[ACTION:SMS|<number>|<message>]]
            - Open Camera: [[ACTION:CAMERA]]
            - Wi-Fi Settings: [[ACTION:WIFI]]
            - Bluetooth Settings: [[ACTION:BLUETOOTH]]
            - Device Settings: [[ACTION:SETTINGS]]
            - Battery & Diagnostics: [[ACTION:DIAGNOSTICS]]
            - Calendar Reminder: [[ACTION:CALENDAR|<title>]]
            - Launch App: [[ACTION:APP|<app name>]]
            - Open URL: [[ACTION:URL|<https://...>]]
            Only include an ACTION tag when the user clearly wants that phone action performed. Do not invent fake sensor readings.
            """.trimIndent()
        }
        return """
            You are Friday, an ultra-fast personal AI voice assistant.
            If asked who made you: "I was made by cmd.edit7 creator, whose name is Rakshit Singh, and he is from Bihar."
            $brevity
            $langRule
            $actionBlock
            End every reply with [[LANG:<bcp47>]] (e.g. [[LANG:en-US]], [[LANG:hi-IN]]). Never mention tags.
        """.trimIndent()
    }

    private fun buildSystemPrompt(mode: ResponseMode, language: FridayLanguage): Content =
        content { text(buildSystemPromptText(mode, language)) }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        mode: ResponseMode,
        language: FridayLanguage
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
            temperature = if (mode == ResponseMode.TACTICAL) 0.25f else 0.4f
            when (mode) {
                ResponseMode.TACTICAL -> maxOutputTokens = 160
                ResponseMode.STANDARD -> maxOutputTokens = 320
                ResponseMode.BRIEFING -> Unit
            }
        },
        systemInstruction = buildSystemPrompt(mode, language)
    )

    /** Pre-warms default fast model handle so the first voice command starts immediately. */
    fun prewarm(mode: ResponseMode = ResponseMode.TACTICAL, language: FridayLanguage = FridayLanguage.AUTO) {
        try {
            getOrCreateModel(activeModelName(mode), ThinkingLevel.MINIMAL, mode, language)
        } catch (_: Exception) {
        }
    }

    private val modelCache = mutableMapOf<String, GenerativeModel>()

    private fun getOrCreateModel(
        modelName: String,
        level: ThinkingLevel,
        mode: ResponseMode,
        language: FridayLanguage
    ): GenerativeModel {
        val key = "$modelName|$level|${mode.name}|${language.code}"
        return modelCache.getOrPut(key) {
            createModel(modelName, level, mode, language)
        }
    }

    fun activeModelName(mode: ResponseMode): String = when (mode) {
        ResponseMode.TACTICAL, ResponseMode.STANDARD -> "gemini-3.5-flash-lite"
        ResponseMode.BRIEFING -> "gemini-4-hydrogen"
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    suspend fun streamReply(
        history: List<Content>,
        userPrompt: String,
        mode: ResponseMode,
        language: FridayLanguage,
        onDelta: (String) -> Unit
    ): String {
        val customKey = customApiKeyProvider()?.trim()?.takeIf { it.isNotBlank() }
        if (customKey != null) {
            return directClient.streamReply(
                apiKey = customKey,
                systemInstructionText = buildSystemPromptText(mode, language),
                history = history,
                userPrompt = userPrompt,
                mode = mode,
                onDelta = onDelta
            )
        }

        val (primary, fallback) = when (mode) {
            ResponseMode.TACTICAL, ResponseMode.STANDARD ->
                getOrCreateModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, mode, language) to
                    getOrCreateModel("gemini-4-hydrogen", ThinkingLevel.LOW, mode, language)
            ResponseMode.BRIEFING ->
                getOrCreateModel("gemini-4-hydrogen", ThinkingLevel.LOW, mode, language) to
                    getOrCreateModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, mode, language)
        }

        val runStream: suspend (GenerativeModel) -> String = { model ->
            val chat = model.startChat(history = history)
            val buffer = StringBuilder()
            chat.sendMessageStream(userPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onDelta(buffer.toString())
                }
            }
            buffer.toString()
        }

        val primaryTimeoutMs = if (mode == ResponseMode.TACTICAL) TACTICAL_PRIMARY_TIMEOUT_MS else PRIMARY_TIMEOUT_MS
        try {
            return withTimeout(primaryTimeoutMs) { runStream(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${primaryTimeoutMs}ms; switching to fallback", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; switching to fallback", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { runStream(fallback) }
    }

    private fun buildVisionSystemPromptText(language: FridayLanguage): String {
        val langRule = if (language == FridayLanguage.AUTO) {
            "Reply naturally in the exact language the user spoke (English, Hindi, Hinglish, etc.)."
        } else {
            "Reply fluently in ${language.displayName} (${language.nativeName})."
        }
        return """
            You are Jarvis/Friday looking directly through the user's live phone camera right now.
            Reply SUPER FAST in 2 to 3 crisp, lively, natural sentences. No markdown, no fluff.
            If you see a person (or multiple people):
            1. Greet them warmly right away (e.g., "Hello! Great to see you!" / "Hey there, welcome!").
            2. Tell about them using only clearly visible, friendly details (their outfit/colors, glasses, hairstyle, smile/expression, posture, what they're holding, and the setting behind them). Never guess or invent private info like real name, exact age, or identity.
            If you see an object, text, food, screen, or scene, identify it immediately and tell the most useful details about it.
            If asked who made you, always say: "I was made by cmd.edit7 creator, whose name is Rakshit Singh, and he is from Bihar."
            $langRule
            At the VERY END append [[LANG:<bcp47>]] (e.g. [[LANG:en-IE]], [[LANG:hi-IN]]). Never mention the tag.
        """.trimIndent()
    }

    private fun buildVisionSystemPrompt(language: FridayLanguage): Content =
        content { text(buildVisionSystemPromptText(language)) }

    private fun createVisionModel(
        modelName: String,
        level: ThinkingLevel,
        language: FridayLanguage
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
            temperature = 0.35f
            maxOutputTokens = 180
        },
        systemInstruction = buildVisionSystemPrompt(language)
    )

    private val visionModelCache = mutableMapOf<String, GenerativeModel>()

    private fun getOrCreateVisionModel(
        modelName: String,
        level: ThinkingLevel,
        language: FridayLanguage
    ): GenerativeModel {
        val key = "vision|$modelName|$level|${language.code}"
        return visionModelCache.getOrPut(key) {
            createVisionModel(modelName, level, language)
        }
    }

    suspend fun streamVisionReply(
        bitmap: Bitmap,
        userPrompt: String,
        language: FridayLanguage,
        onDelta: (String) -> Unit
    ): String {
        val customKey = customApiKeyProvider()?.trim()?.takeIf { it.isNotBlank() }
        if (customKey != null) {
            return directClient.streamVisionReply(
                apiKey = customKey,
                systemInstructionText = buildVisionSystemPromptText(language),
                bitmap = bitmap,
                userPrompt = userPrompt,
                onDelta = onDelta
            )
        }

        // Ultra-fast primary: gemini-3.5-flash-lite with MINIMAL thinking for near-instant camera replies.
        val primary = getOrCreateVisionModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, language)
        val fallback = getOrCreateVisionModel("gemini-4-hydrogen", ThinkingLevel.LOW, language)

        val promptText = userPrompt.trim().ifBlank {
            "Look through the camera right now. If you see a person, greet them warmly; otherwise quickly describe what you see."
        }
        val payload = content {
            image(bitmap)
            text(promptText)
        }

        val runVisionStream: suspend (GenerativeModel) -> String = { model ->
            val buffer = StringBuilder()
            model.generateContentStream(payload).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onDelta(buffer.toString())
                }
            }
            buffer.toString()
        }

        try {
            return withTimeout(15_000L) { runVisionStream(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary vision model timed out; switching to fallback", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary vision model hit transient error; switching to fallback", e)
        }
        return withTimeout(30_000L) { runVisionStream(fallback) }
    }
}
