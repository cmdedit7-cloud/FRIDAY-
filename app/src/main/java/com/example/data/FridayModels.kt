package com.example.data

import java.util.UUID

enum class ResponseMode(
    val label: String,
    val badge: String,
    val description: String,
    val modelLabel: String
) {
    TACTICAL(
        label = "Tactical",
        badge = "ULTRA FAST",
        description = "1–2 punchy sentences for instant voice replies.",
        modelLabel = "Flash-Lite · Minimal"
    ),
    STANDARD(
        label = "Standard",
        badge = "BALANCED",
        description = "Crisp, natural answers with quick actions.",
        modelLabel = "Flash-Lite · Minimal"
    ),
    BRIEFING(
        label = "Briefing",
        badge = "DEEP",
        description = "Detailed reasoning & step-by-step tactical breakdowns.",
        modelLabel = "Hydrogen · Low + Failover"
    )
}

enum class FridayVoiceProfile(
    val label: String,
    val subtitle: String,
    val geminiVoiceName: String,
    val pitch: Float,
    val defaultRate: Float,
    val preferredEnglishLocales: List<String>,
    val preferFemale: Boolean
) {
    FILM_FRIDAY(
        label = "Kore",
        subtitle = "Firm crisp female AI",
        geminiVoiceName = "Kore",
        pitch = 1.04f,
        defaultRate = 1.04f,
        preferredEnglishLocales = listOf("en-ie", "en-gb", "en-au", "en-us"),
        preferFemale = true
    ),
    BRITISH_AI(
        label = "Sulafat",
        subtitle = "Warm smooth female tone",
        geminiVoiceName = "Sulafat",
        pitch = 0.99f,
        defaultRate = 1.00f,
        preferredEnglishLocales = listOf("en-gb", "en-au", "en-us"),
        preferFemale = true
    ),
    TACTICAL(
        label = "Zephyr",
        subtitle = "Bright rapid female voice",
        geminiVoiceName = "Zephyr",
        pitch = 1.06f,
        defaultRate = 1.14f,
        preferredEnglishLocales = listOf("en-ie", "en-gb", "en-us"),
        preferFemale = true
    ),
    WARM_STUDIO(
        label = "Aoede",
        subtitle = "Breezy natural female",
        geminiVoiceName = "Aoede",
        pitch = 1.02f,
        defaultRate = 1.00f,
        preferredEnglishLocales = listOf("en-us", "en-gb", "en-in"),
        preferFemale = true
    )
}

enum class LiveSheet {
    NONE,
    ACTIONS,
    TUNING,
    LANGUAGE,
    CHAT
}

enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM_ERROR
}

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: MessageRole,
    val text: String,
    val latencyMs: Long? = null,
    val actionBadge: ActionBadge? = null,
    val isLocalInstant: Boolean = false,
    val languageTag: String? = null
)

enum class FridayLanguage(
    val code: String,
    val shortBadge: String,
    val displayName: String,
    val nativeName: String
) {
    AUTO("auto", "AUTO", "Auto-Detect", "All Languages"),
    ENGLISH_US("en-US", "EN", "English (US)", "English"),
    ENGLISH_IN("en-IN", "EN-IN", "English (India / Hinglish)", "Indian English"),
    HINDI("hi-IN", "HI", "Hindi", "हिन्दी"),
    BENGALI("bn-IN", "BN", "Bengali", "বাংলা"),
    TAMIL("ta-IN", "TA", "Tamil", "தமிழ்"),
    TELUGU("te-IN", "TE", "Telugu", "తెలుగు"),
    MARATHI("mr-IN", "MR", "Marathi", "मराठी"),
    PUNJABI("pa-IN", "PA", "Punjabi", "ਪੰਜਾਬੀ"),
    GUJARATI("gu-IN", "GU", "Gujarati", "ગુજરાતી"),
    KANNADA("kn-IN", "KN", "Kannada", "ಕನ್ನಡ"),
    MALAYALAM("ml-IN", "ML", "Malayalam", "മലയാളം"),
    URDU("ur-PK", "UR", "Urdu", "اردو"),
    SPANISH("es-ES", "ES", "Spanish", "Español"),
    FRENCH("fr-FR", "FR", "French", "Français"),
    GERMAN("de-DE", "DE", "German", "Deutsch"),
    PORTUGUESE("pt-BR", "PT", "Portuguese", "Português"),
    ITALIAN("it-IT", "IT", "Italian", "Italiano"),
    RUSSIAN("ru-RU", "RU", "Russian", "Русский"),
    ARABIC("ar-SA", "AR", "Arabic", "العربية"),
    CHINESE("zh-CN", "ZH", "Chinese (Mandarin)", "中文"),
    JAPANESE("ja-JP", "JA", "Japanese", "日本語"),
    KOREAN("ko-KR", "KO", "Korean", "한국어"),
    TURKISH("tr-TR", "TR", "Turkish", "Türkçe"),
    INDONESIAN("id-ID", "ID", "Indonesian", "Bahasa Indonesia"),
    VIETNAMESE("vi-VN", "VI", "Vietnamese", "Tiếng Việt"),
    THAI("th-TH", "TH", "Thai", "ไทย"),
    PERSIAN("fa-IR", "FA", "Persian", "فارسی"),
    FILIPINO("fil-PH", "FIL", "Filipino", "Tagalog"),
    MALAY("ms-MY", "MS", "Malay", "Bahasa Melayu"),
    DUTCH("nl-NL", "NL", "Dutch", "Nederlands"),
    POLISH("pl-PL", "PL", "Polish", "Polski"),
    UKRAINIAN("uk-UA", "UK", "Ukrainian", "Українська"),
    GREEK("el-GR", "EL", "Greek", "Ελληνικά"),
    SWEDISH("sv-SE", "SV", "Swedish", "Svenska"),
    HEBREW("he-IL", "HE", "Hebrew", "עברית");

    companion object {
        fun fromCode(tag: String?): FridayLanguage? {
            if (tag.isNullOrBlank()) return null
            val normalized = tag.trim().lowercase()
            return entries.firstOrNull { it.code.lowercase() == normalized }
                ?: entries.firstOrNull {
                    it != AUTO && it.code.substringBefore("-").lowercase() == normalized.substringBefore("-")
                }
        }
    }
}

data class ActionBadge(
    val label: String,
    val succeeded: Boolean,
    val detail: String
)

data class DeviceTelemetry(
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false,
    val deviceModel: String = "",
    val androidVersion: String = "",
    val freeRamMb: Long = 0L,
    val totalRamMb: Long = 0L,
    val freeStorageGb: Float = 0f,
    val torchOn: Boolean = false,
    val hasTorch: Boolean = false
)

sealed interface CommandOutcome {
    data class Handled(
        val reply: String,
        val actionLabel: String,
        val succeeded: Boolean = true,
        val detail: String = ""
    ) : CommandOutcome
}

data class FridayUiState(
    val liveModeActive: Boolean = false,
    val autoLoopLiveTalk: Boolean = false,
    val isListening: Boolean = false,
    val isThinking: Boolean = false,
    val isSpeaking: Boolean = false,
    val isExecuting: Boolean = false,
    val audioLevel: Float = 0f,
    val liveHeardText: String = "",
    val liveReplyText: String = "",
    val chatInput: String = "",
    val chatMessages: List<ChatMessage> = emptyList(),
    val lastActionBadge: ActionBadge? = null,
    val actionPulseKey: Int = 0,
    val errorMessage: String? = null,
    val statusNotice: String? = null,
    val activeSheet: LiveSheet = LiveSheet.NONE,
    val telemetry: DeviceTelemetry = DeviceTelemetry(),
    val responseMode: ResponseMode = ResponseMode.TACTICAL,
    val voiceProfile: FridayVoiceProfile = FridayVoiceProfile.FILM_FRIDAY,
    val activeVoiceBadge: String = "UNLIMITED VOICE",
    val selectedLanguage: FridayLanguage = FridayLanguage.AUTO,
    val detectedLanguageTag: String? = null,
    val autoSpeak: Boolean = true,
    val unlimitedDeviceVoice: Boolean = true,
    val localInstantRouting: Boolean = true,
    val speechRate: Float = 1.08f,
    val lastLatencyMs: Long? = null,
    val lastWasInstant: Boolean = false,
    val totalCommands: Int = 0,
    val activeModelTag: String = "gemini-3.5-flash-lite",
    val backgroundRunning: Boolean = false,
    val wakeWordEnabled: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val hasBatteryUnrestricted: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val showSetupDialog: Boolean = false,
    val alwaysActiveEnabled: Boolean = true,
    val visionOpen: Boolean = false,
    val visionAnalyzing: Boolean = false,
    val visionReply: String = "",
    val visionLatencyMs: Long? = null,
    val visionPrompt: String = "",
    val visionAutoScan: Boolean = false,
    val visionUseFrontCamera: Boolean = false,
    val visionError: String? = null,
    val customVoiceConfigured: Boolean = true,
    val hasCustomApiKey: Boolean = false,
    val customApiKeyHint: String? = null
)
