package com.example.core

import com.example.data.CommandOutcome
import java.util.Locale

data class ParsedAiReply(
    val displayText: String,
    val actionOutcome: CommandOutcome.Handled?,
    val detectedLanguageTag: String?
)

class LocalCommandRouter(private val executor: DeviceTaskExecutor) {

    private val wakePrefixRegex = Regex(
        """(?:^|.*[\s,])(?:(?:hey|ok|okay|hi|hello|yo|listen|sun|suno|हे|है|हाय|हेलो|ओके|सुन|सुनो)\s+)?(friday|firday|fridey|jarvis|jarves|फ्राइडे|फ़्राइडे|जार्विस)[,.:!?\s]*(.*)$""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private val timerPattern = Regex(
        """(?:set\s+(?:a\s+)?)?timer(?:\s+for)?\s+(\d+)\s*(h|hr|hrs|hour|hours|m|min|mins|minute|minutes|s|sec|secs|second|seconds)""",
        RegexOption.IGNORE_CASE
    )
    private val alarmPattern = Regex(
        """(?:set\s+(?:an\s+)?)?alarm(?:\s+for|\s+at)?\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""",
        RegexOption.IGNORE_CASE
    )
    private val searchPattern = Regex(
        """^(?:search(?:\s+about|\s+for|\s+web\s+for|\s+on\s+google)?|google(?:\s+about)?|look\s+up)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val navPattern = Regex(
        """^(?:navigate\s+to|directions\s+to|maps?\s+for)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val callPattern = Regex(
        """^(?:call|dial)\s+([+\d\s\-()*#]{3,})$""",
        RegexOption.IGNORE_CASE
    )
    private val launchPattern = Regex(
        """^(?:please\s+)?(?:open|launch|start|run)\s+(?:the\s+|my\s+)?(.+?)(?:\s+app)?$""",
        RegexOption.IGNORE_CASE
    )
    private val hindiLaunchPattern = Regex(
        """^(.+?)\s+(?:app\s+)?(?:kholo|khol\s+do|chalu\s+karo|open\s+karo|खोलो|खोल\s+दो|चालू\s+करो)$""",
        RegexOption.IGNORE_CASE
    )
    private val reminderPattern = Regex(
        """^(?:remind\s+me\s+to|add\s+(?:a\s+)?(?:event|reminder)(?:\s+for)?)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val directiveRegex = Regex("""\[\[ACTION:([^\]]+)]]""")
    private val langRegex = Regex("""\[\[LANG:([^\]]+)]]""")
    private val anyTagStartRegex = Regex("""\[\[(?:ACTION|LANG):""")

    /**
     * Checks if speech contains "Hey Friday" / "Friday" / "Jarvis" (including common speech variants).
     * Returns Pair(matchedWakeWord, remainingCommandText).
     */
    fun extractWakeCommand(raw: String): Pair<Boolean, String> {
        val trimmed = raw.trim()
        val match = wakePrefixRegex.matchEntire(trimmed) ?: return false to trimmed
        val command = match.groupValues[2].trim()
        return true to command
    }

    /**
     * Detects live camera vision commands like "look the see about this",
     * "see the person and greet him tell about him", "camera se dekho", etc.
     */
    fun isVisionCommand(raw: String): Boolean {
        val (_, stripped) = extractWakeCommand(raw)
        val lower = (if (stripped.isNotBlank()) stripped else raw).trim().lowercase(Locale.US)
        if (lower.isBlank()) return false

        val hasExplicitCamera = Regex("""\b(camera|कैमरा)\b""").containsMatchIn(lower)

        // Never hijack general topic questions like "tell about AI" or "what is Python" unless camera is explicitly requested
        val nonVisualTopic = Regex(
            """\b(ai|a\.i\.|artificial intelligence|machine learning|python|java|coding|code|programming|history|science|math|physics|chemistry|biology|space|planet|earth|india|bihar|weather|mausam|news|story|joke|song)\b"""
        ).containsMatchIn(lower)
        if (nonVisualTopic && !hasExplicitCamera) return false

        val strongPhrases = listOf(
            "use camera", "use the camera", "with camera", "with the camera",
            "look through camera", "look the see", "look and see", "look at see",
            "look at me", "look at him", "look at her", "look at them",
            "look at this", "look at that", "look this", "look here",
            "see the person", "see this person", "see him", "see her",
            "see them", "see me", "see this", "see that", "see about this",
            "greet him", "greet her", "greet them", "greet me",
            "greet the person", "say hi to him", "say hi to her",
            "say hello to him", "say hello to her", "wish him", "wish her",
            "tell about him", "tell me about him", "tell about her", "tell me about her",
            "tell about the person", "describe him", "describe her",
            "what do you see", "what can you see", "who is this", "who is he",
            "who is she", "who is there", "who is in front", "scan this", "look around",
            "camera se dekho", "camera khol ke dekho", "dekh ke batao",
            "dekho kaun hai", "samne kaun hai", "kya dikh raha hai",
            "mujhe dekho", "ise dekho", "inhe dekho", "unhe greet karo",
            "camera on karke dekho", "ye kaun hai", "yeh kaun hai",
            "unke bare mein", "unke baare mein"
        )
        if (strongPhrases.any { it in lower }) return true

        val hasCameraOrPerson = hasExplicitCamera ||
            Regex("""\b(person|guy|man|girl|woman|boy|friend)\b""").containsMatchIn(lower)
        val hasVisionVerb = Regex(
            """\b(look|see|greet|scan|describe|dekho|dekh|dikh|identify|read)\b"""
        ).containsMatchIn(lower)
        return hasCameraOrPerson && hasVisionVerb
    }

    fun tryHandleInstant(rawInput: String): CommandOutcome.Handled? {
        val (_, stripped) = extractWakeCommand(rawInput)
        val text = if (stripped.isNotBlank()) stripped else rawInput.trim()
        val lower = text.lowercase(Locale.US)
        if (lower.isBlank()) return null

        if (lower.contains("flashlight") || lower.contains("torch") || lower.contains("flash light") ||
            lower.contains("टॉर्च") || lower.contains("linterna") || lower.contains("lampe")
        ) {
            return when {
                lower.contains("off") || lower.contains("disable") || lower.contains("stop") ||
                    lower.contains("बंद") || lower.contains("apaga") || lower.contains("éteins") ->
                    executor.setTorch(false)
                lower.contains("on") || lower.contains("enable") || lower.contains("start") ||
                    lower.contains("चालू") || lower.contains("जलाओ") || lower.contains("enciende") || lower.contains("allume") ->
                    executor.setTorch(true)
                else -> executor.setTorch(null)
            }
        }

        timerPattern.find(lower)?.let { match ->
            val count = match.groupValues[1].toIntOrNull() ?: return@let
            val unit = match.groupValues[2]
            val seconds = when {
                unit.startsWith("h") -> count * 3600
                unit.startsWith("m") -> count * 60
                else -> count
            }
            return executor.startTimer(seconds, "Timer")
        }

        alarmPattern.find(lower)?.let { match ->
            var hour = match.groupValues[1].toIntOrNull() ?: return@let
            val minute = match.groupValues[2].toIntOrNull() ?: 0
            val meridiem = match.groupValues[3].lowercase(Locale.US)
            if (meridiem == "pm" && hour in 1..11) hour += 12
            if (meridiem == "am" && hour == 12) hour = 0
            return executor.setAlarm(hour, minute, "Alarm")
        }

        val creatorPatterns = listOf(
            "who made you", "who make you", "who created you", "who built you",
            "who developed you", "who is your creator", "who is your maker",
            "who is your developer", "who is your owner", "who is your boss",
            "your creator", "your maker", "made by whom",
            "kisne banaya", "tumhe kisne", "tujhe kisne", "aapko kisne",
            "किसने बनाया", "तुम्हें किसने", "आपको किसने", "creator kaun", "malik kaun"
        )
        if (creatorPatterns.any { it in lower }) {
            return CommandOutcome.Handled(
                reply = "I was made by cmd.edit7 creator, whose name is Rakshit Singh, and he is from Bihar.",
                actionLabel = "CREATOR · CMD.EDIT7",
                succeeded = true,
                detail = "Rakshit Singh · Bihar"
            )
        }

        val statusKeywords = setOf("battery", "battery level", "status", "diagnostics", "system status", "device status")
        if (lower in statusKeywords || lower.contains("how much battery") || lower.contains("battery percent")) {
            return executor.reportDiagnostics()
        }

        val timeKeywords = setOf("time", "what time is it", "current time", "date", "what is the date", "today's date", "kitne baje", "time batao")
        if (timeKeywords.any { lower == it || lower.contains(it) && it.length > 5 }) {
            return executor.reportTime()
        }

        SafeMathEvaluator.tryEvaluate(text)?.let { value ->
            return CommandOutcome.Handled(
                reply = "Result: $value",
                actionLabel = "MATH",
                succeeded = true,
                detail = value
            )
        }

        callPattern.matchEntire(text)?.let { match ->
            return executor.openDialer(match.groupValues[1].trim())
        }

        navPattern.matchEntire(text)?.let { match ->
            return executor.openMaps(match.groupValues[1].trim())
        }

        searchPattern.matchEntire(text)?.let { match ->
            return executor.searchWeb(match.groupValues[1].trim())
        }

        reminderPattern.matchEntire(text)?.let { match ->
            return executor.createCalendarEvent(match.groupValues[1].trim())
        }

        val launchTarget = launchPattern.matchEntire(text)?.groupValues?.get(1)
            ?: hindiLaunchPattern.matchEntire(text)?.groupValues?.get(1)
        if (!launchTarget.isNullOrBlank()) {
            val target = launchTarget
                .trim()
                .lowercase(Locale.US)
                .removePrefix("the ")
                .removePrefix("my ")
                .removeSuffix(" app")
                .trim()
            return when (target) {
                "camera" -> executor.openCamera()
                "wifi", "wi-fi", "wifi settings" -> executor.openSettings("wifi")
                "bluetooth", "bt", "bluetooth settings" -> executor.openSettings("bluetooth")
                "settings", "system settings" -> executor.openSettings("main")
                "display", "brightness" -> executor.openSettings("display")
                "sound", "volume" -> executor.openSettings("sound")
                "dialer", "phone" -> executor.openDialer()
                "maps", "map" -> executor.openMaps("")
                else -> executor.openApp(target)
            }
        }

        return null
    }

    fun extractAndExecuteAiAction(rawReply: String): ParsedAiReply {
        val detectedLang = langRegex.find(rawReply)?.groupValues?.getOrNull(1)?.trim()
        val foundAction = directiveRegex.find(rawReply)
        val display = rawReply
            .replace(directiveRegex, "")
            .replace(langRegex, "")
            .trim()

        val outcome = foundAction?.let { match ->
            val fields = match.groupValues[1].split("|").map { it.trim() }
            if (fields.isEmpty()) return@let null
            when (fields[0].uppercase(Locale.US)) {
                "TORCH" -> when (fields.getOrNull(1)?.uppercase(Locale.US)) {
                    "ON" -> executor.setTorch(true)
                    "OFF" -> executor.setTorch(false)
                    else -> executor.setTorch(null)
                }
                "TIMER" -> {
                    val sec = fields.getOrNull(1)?.toIntOrNull() ?: 60
                    val label = fields.getOrNull(2).orEmpty().ifBlank { "Timer" }
                    executor.startTimer(sec, label)
                }
                "ALARM" -> {
                    val hour = fields.getOrNull(1)?.toIntOrNull() ?: 7
                    val min = fields.getOrNull(2)?.toIntOrNull() ?: 0
                    val label = fields.getOrNull(3).orEmpty().ifBlank { "Alarm" }
                    executor.setAlarm(hour, min, label)
                }
                "SEARCH" -> executor.searchWeb(fields.getOrNull(1).orEmpty())
                "MAPS" -> executor.openMaps(fields.getOrNull(1).orEmpty())
                "DIAL" -> executor.openDialer(fields.getOrNull(1).orEmpty())
                "SMS" -> executor.openSms(fields.getOrNull(1).orEmpty(), fields.getOrNull(2).orEmpty())
                "CAMERA" -> executor.openCamera()
                "WIFI" -> executor.openSettings("wifi")
                "BLUETOOTH" -> executor.openSettings("bluetooth")
                "SETTINGS" -> executor.openSettings("main")
                "BATTERY", "DIAGNOSTICS" -> executor.reportDiagnostics()
                "CALENDAR" -> executor.createCalendarEvent(fields.getOrNull(1).orEmpty())
                "APP" -> executor.openApp(fields.getOrNull(1).orEmpty())
                "URL" -> executor.openUrl(fields.getOrNull(1).orEmpty())
                else -> null
            }
        }

        return ParsedAiReply(
            displayText = display,
            actionOutcome = outcome,
            detectedLanguageTag = detectedLang
        )
    }

    fun stripTagsForStreaming(partial: String): String {
        val match = anyTagStartRegex.find(partial)
        return if (match != null) partial.substring(0, match.range.first).trimEnd() else partial
    }
}
