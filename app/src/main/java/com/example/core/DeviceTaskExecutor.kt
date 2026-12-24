package com.example.core

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import com.example.data.CommandOutcome
import com.example.data.DeviceTelemetry
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DeviceTaskExecutor(private val context: Context) {

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private var torchCameraId: String? = null
    private var currentTorchState: Boolean = false
    private var onTorchChanged: ((Boolean) -> Unit)? = null

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCameraId) {
                currentTorchState = enabled
                onTorchChanged?.invoke(enabled)
            }
        }
    }

    init {
        torchCameraId = findTorchCameraId()
        try {
            cameraManager?.registerTorchCallback(torchCallback, null)
        } catch (_: Exception) {
            // Device may lack torch callback support
        }
    }

    fun setTorchListener(listener: (Boolean) -> Unit) {
        onTorchChanged = listener
    }

    fun release() {
        try {
            cameraManager?.unregisterTorchCallback(torchCallback)
        } catch (_: Exception) {
            // Ignore teardown errors
        }
        onTorchChanged = null
    }

    private fun findTorchCameraId(): String? {
        val manager = cameraManager ?: return null
        return try {
            manager.cameraIdList.firstOrNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            } ?: manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {
            null
        }
    }

    fun readTelemetry(): DeviceTelemetry {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val actMgr = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        actMgr?.getMemoryInfo(memInfo)
        val freeRamMb = memInfo.availMem / (1024L * 1024L)
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)

        val statFs = StatFs(Environment.getDataDirectory().path)
        val freeStorageGb = (statFs.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)).toFloat()

        return DeviceTelemetry(
            batteryPercent = pct,
            isCharging = charging,
            deviceModel = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
            androidVersion = "Android ${Build.VERSION.RELEASE}",
            freeRamMb = freeRamMb,
            totalRamMb = totalRamMb,
            freeStorageGb = freeStorageGb,
            torchOn = currentTorchState,
            hasTorch = torchCameraId != null
        )
    }

    fun setTorch(enable: Boolean?): CommandOutcome.Handled {
        val id = torchCameraId ?: findTorchCameraId()?.also { torchCameraId = it }
        if (id == null || cameraManager == null) {
            return CommandOutcome.Handled(
                reply = "No flashlight hardware detected on this device.",
                actionLabel = "FLASHLIGHT",
                succeeded = false,
                detail = "Unavailable"
            )
        }
        val target = enable ?: !currentTorchState
        return try {
            cameraManager.setTorchMode(id, target)
            currentTorchState = target
            onTorchChanged?.invoke(target)
            CommandOutcome.Handled(
                reply = if (target) "Flashlight online." else "Flashlight powered down.",
                actionLabel = if (target) "TORCH ON" else "TORCH OFF",
                succeeded = true,
                detail = if (target) "Active" else "Standby"
            )
        } catch (e: Exception) {
            CommandOutcome.Handled(
                reply = "Could not toggle flashlight: ${e.localizedMessage ?: "hardware busy"}.",
                actionLabel = "FLASHLIGHT",
                succeeded = false,
                detail = "Error"
            )
        }
    }

    fun startTimer(seconds: Int, label: String): CommandOutcome.Handled {
        val safeSec = seconds.coerceAtLeast(1)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, safeSec)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Friday Timer" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = safeLaunch(intent)
        val formatted = formatDuration(safeSec)
        return CommandOutcome.Handled(
            reply = if (ok) "Timer armed for $formatted." else "No clock app available to set timer.",
            actionLabel = "TIMER · $formatted",
            succeeded = ok,
            detail = label.ifBlank { "Friday Timer" }
        )
    }

    fun setAlarm(hour: Int, minute: Int, label: String): CommandOutcome.Handled {
        val h = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, h)
            putExtra(AlarmClock.EXTRA_MINUTES, m)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Friday Alarm" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = safeLaunch(intent)
        val timeText = String.format(Locale.US, "%02d:%02d", h, m)
        return CommandOutcome.Handled(
            reply = if (ok) "Alarm set for $timeText." else "No clock app available for alarms.",
            actionLabel = "ALARM · $timeText",
            succeeded = ok,
            detail = label.ifBlank { "Friday Alarm" }
        )
    }

    fun openCamera(): CommandOutcome.Handled {
        val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = safeLaunch(intent)
        return CommandOutcome.Handled(
            reply = if (ok) "Camera optics online." else "Camera app unavailable.",
            actionLabel = "CAMERA",
            succeeded = ok
        )
    }

    fun openDialer(number: String = ""): CommandOutcome.Handled {
        val sanitized = number.filter { it.isDigit() || it in "+*#-" }
        val intent = Intent(Intent.ACTION_DIAL).apply {
            if (sanitized.isNotBlank()) data = Uri.parse("tel:$sanitized")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = safeLaunch(intent)
        return CommandOutcome.Handled(
            reply = if (ok) {
                if (sanitized.isNotBlank()) "Dialer staged for $sanitized." else "Dialer ready."
            } else "Phone dialer unavailable.",
            actionLabel = "DIALER",
            succeeded = ok,
            detail = sanitized
        )
    }

    fun openSms(number: String, body: String): CommandOutcome.Handled {
        val sanitized = number.filter { it.isDigit() || it in "+-" }
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:$sanitized")
            if (body.isNotBlank()) putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = safeLaunch(intent)
        return CommandOutcome.Handled(
            reply = if (ok) "Message draft opened." else "SMS app unavailable.",
            actionLabel = "MESSAGE",
            succeeded = ok
        )
    }

    fun openSettings(target: String = "main"): CommandOutcome.Handled {
        val action = when (target.lowercase(Locale.US)) {
            "wifi", "wi-fi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth", "bt" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display", "brightness" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound", "volume" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Intent.ACTION_POWER_USAGE_SUMMARY
            else -> Settings.ACTION_SETTINGS
        }
        val label = when (target.lowercase(Locale.US)) {
            "wifi", "wi-fi" -> "WI-FI SETTINGS"
            "bluetooth", "bt" -> "BLUETOOTH"
            "display", "brightness" -> "DISPLAY"
            "sound", "volume" -> "SOUND"
            "battery" -> "BATTERY"
            else -> "SETTINGS"
        }
        val ok = safeLaunch(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return CommandOutcome.Handled(
            reply = if (ok) "Opening $label." else "Could not open settings panel.",
            actionLabel = label,
            succeeded = ok
        )
    }

    fun searchWeb(query: String): CommandOutcome.Handled {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return openUrl("https://www.google.com", "BROWSER")
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = safeLaunch(intent)
        return CommandOutcome.Handled(
            reply = if (ok) "Searching web for \"$trimmed\"." else "No browser available.",
            actionLabel = "SEARCH",
            succeeded = ok,
            detail = trimmed
        )
    }

    fun openMaps(query: String): CommandOutcome.Handled {
        val trimmed = query.trim()
        val uri = if (trimmed.isBlank()) {
            Uri.parse("geo:0,0")
        } else {
            Uri.parse("geo:0,0?q=${URLEncoder.encode(trimmed, "UTF-8")}")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = safeLaunch(intent) ||
            safeLaunch(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://maps.google.com/?q=${URLEncoder.encode(trimmed, "UTF-8")}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        return CommandOutcome.Handled(
            reply = if (ok) {
                if (trimmed.isBlank()) "Navigation ready." else "Plotting route to $trimmed."
            } else "Maps unavailable.",
            actionLabel = "MAPS",
            succeeded = ok,
            detail = trimmed
        )
    }

    fun createCalendarEvent(title: String): CommandOutcome.Handled {
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title.ifBlank { "Friday Reminder" })
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, System.currentTimeMillis() + 3600_000L)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = safeLaunch(intent)
        return CommandOutcome.Handled(
            reply = if (ok) "Calendar event staged: \"$title\"." else "Calendar app unavailable.",
            actionLabel = "CALENDAR",
            succeeded = ok,
            detail = title
        )
    }

    fun openApp(appKey: String): CommandOutcome.Handled {
        val key = appKey.lowercase(Locale.US)
            .removePrefix("the ")
            .removePrefix("my ")
            .removeSuffix(" app")
            .trim()
        val packages = when {
            "youtube" in key || key == "yt" || "यूट्यूब" in key -> listOf("com.google.android.youtube") to "https://m.youtube.com"
            "whatsapp" in key || "व्हाट्सएप" in key -> listOf("com.whatsapp", "com.whatsapp.w4b") to null
            "instagram" in key || key == "insta" -> listOf("com.instagram.android") to "https://www.instagram.com"
            "telegram" in key -> listOf("org.telegram.messenger", "org.telegram.messenger.web") to null
            "snapchat" in key || key == "snap" -> listOf("com.snapchat.android") to null
            "facebook" in key || key == "fb" -> listOf("com.facebook.katana", "com.facebook.lite") to "https://m.facebook.com"
            "netflix" in key -> listOf("com.netflix.mediaclient") to null
            "spotify" in key -> listOf("com.spotify.music") to "https://open.spotify.com"
            "gmail" in key || "mail" in key -> listOf("com.google.android.gm") to null
            "play store" in key || "playstore" in key -> listOf("com.android.vending") to null
            "map" in key -> listOf("com.google.android.apps.maps") to "https://maps.google.com"
            "chrome" in key || "browser" in key -> listOf("com.android.chrome") to "https://www.google.com"
            "calc" in key -> listOf("com.google.android.calculator", "com.android.calculator2", "com.sec.android.app.popupcalculator") to null
            "clock" in key || "alarm" in key -> listOf("com.google.android.deskclock", "com.android.deskclock", "com.sec.android.app.clockpackage") to null
            "calendar" in key -> listOf("com.google.android.calendar") to null
            "photo" in key || "gallery" in key -> listOf("com.google.android.apps.photos", "com.sec.android.gallery3d") to null
            "camera" in key -> return openCamera()
            else -> null
        }

        val pm = context.packageManager
        if (packages != null) {
            for (pkg in packages.first) {
                val launch = pm.getLaunchIntentForPackage(pkg)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (launch != null && safeLaunch(launch)) {
                    return CommandOutcome.Handled(
                        reply = "Opening ${key.replaceFirstChar { it.uppercase() }}.",
                        actionLabel = "OPEN · ${key.uppercase(Locale.US)}",
                        succeeded = true
                    )
                }
            }
            val fallbackUrl = packages.second
            if (fallbackUrl != null) {
                return openUrl(fallbackUrl, key.uppercase(Locale.US))
            }
        }

        // Dynamic lookup across all launcher apps on the phone (e.g., Telegram, games, notes, etc.)
        try {
            val launcherQuery = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(launcherQuery, 0)
            val matched = resolved.firstOrNull { info ->
                val label = info.loadLabel(pm).toString().lowercase(Locale.US)
                label == key || (key.length >= 3 && label.contains(key))
            }
            if (matched != null) {
                val pkg = matched.activityInfo.packageName
                val displayName = matched.loadLabel(pm).toString()
                val launch = pm.getLaunchIntentForPackage(pkg)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (launch != null && safeLaunch(launch)) {
                    return CommandOutcome.Handled(
                        reply = "Opening $displayName.",
                        actionLabel = "OPEN · ${displayName.uppercase(Locale.US)}",
                        succeeded = true
                    )
                }
            }
        } catch (_: Exception) {
        }

        return if (packages != null) {
            CommandOutcome.Handled(
                reply = "${key.replaceFirstChar { it.uppercase() }} isn't installed on this phone.",
                actionLabel = "OPEN",
                succeeded = false,
                detail = key
            )
        } else {
            searchWeb(appKey)
        }
    }

    fun openUrl(url: String, label: String = "LINK"): CommandOutcome.Handled {
        val normalized = if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"
        val ok = safeLaunch(
            Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return CommandOutcome.Handled(
            reply = if (ok) "Opening $label." else "Browser unavailable.",
            actionLabel = label,
            succeeded = ok,
            detail = normalized
        )
    }

    fun reportDiagnostics(): CommandOutcome.Handled {
        val t = readTelemetry()
        val storageText = String.format(Locale.US, "%.1f GB", t.freeStorageGb)
        val chargeTag = if (t.isCharging) "charging" else "on battery"
        return CommandOutcome.Handled(
            reply = "Power at ${t.batteryPercent}% ($chargeTag). Memory: ${t.freeRamMb} MB free of ${t.totalRamMb} MB. Storage: $storageText available. ${t.deviceModel} running ${t.androidVersion}.",
            actionLabel = "DIAGNOSTICS",
            succeeded = true,
            detail = "${t.batteryPercent}% · ${t.freeRamMb}MB RAM"
        )
    }

    fun reportTime(): CommandOutcome.Handled {
        val now = Date()
        val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault()).format(now)
        val dateFmt = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(now)
        return CommandOutcome.Handled(
            reply = "It's $timeFmt on $dateFmt.",
            actionLabel = "TIME",
            succeeded = true,
            detail = timeFmt
        )
    }

    private fun formatDuration(totalSeconds: Int): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return buildString {
            if (h > 0) append("${h}h ")
            if (m > 0) append("${m}m ")
            if (s > 0 || isEmpty()) append("${s}s")
        }.trim()
    }

    private fun safeLaunch(intent: Intent): Boolean {
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
