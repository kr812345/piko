package com.krishna.piko.hands

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

class ClockTool : Tool {
    override val name = "clock"
    override fun schema() = functionSchema(
        name,
        "Current local date and time.",
        objectSchema(JSONObject()),
    )

    override fun run(args: JSONObject): String {
        return DateTimeFormatter.ofPattern("EEEE dd MMMM yyyy, HH:mm").format(java.time.LocalDateTime.now())
    }
}

class NoteTool(
    private val file: File,
    override val name: String,
    private val description: String,
    private val needsText: Boolean,
) : Tool {
    override fun schema(): JSONObject {
        val properties = if (needsText) {
            JSONObject().put("text", stringProp("The note text"))
        } else {
            JSONObject()
        }
        val required = if (needsText) listOf("text") else emptyList()
        return functionSchema(name, description, objectSchema(properties, required))
    }

    override fun run(args: JSONObject): String {
        val lines = read()
        return when (name) {
            "note" -> {
                val text = args.optString("text").trim()
                if (text.isEmpty()) return "note needs text"
                file.parentFile?.mkdirs()
                file.appendText(text + "\n")
                "saved"
            }
            "list_notes" -> if (lines.isEmpty()) "the list is empty" else lines.joinToString("\n")
            "complete_note" -> rewrite(lines, args.optString("text"), mark = true)
            "delete_note" -> rewrite(lines, args.optString("text"), mark = false)
            else -> "unknown note action"
        }
    }

    private fun read(): List<String> {
        if (!file.isFile) return emptyList()
        return file.readLines().map { it.trimEnd() }.filter { it.isNotBlank() }
    }

    private fun rewrite(lines: List<String>, query: String, mark: Boolean): String {
        val needle = query.trim()
        if (needle.isEmpty()) return "needs the note text"
        val index = lines.indexOfFirst { it.replace("[x] ", "", ignoreCase = true).contains(needle, ignoreCase = true) }
        if (index < 0) return "no matching note"
        val next = lines.toMutableList()
        if (mark) {
            val bare = next[index].removePrefix("[x] ").removePrefix("[X] ")
            next[index] = "[x] $bare"
        } else {
            next.removeAt(index)
        }
        file.writeText(if (next.isEmpty()) "" else next.joinToString("\n") + "\n")
        return if (mark) "marked done" else "deleted"
    }
}

class DateMathTool : Tool {
    override val name = "date_math"
    override fun schema() = functionSchema(
        name,
        "Date arithmetic. op is until, add, or weekday. until and weekday take an ISO date. add takes days.",
        objectSchema(
            JSONObject()
                .put("op", stringProp("until, add, or weekday"))
                .put("date", stringProp("ISO date, for example 2026-03-01"))
                .put("days", intProp("Days to add, negative to go back")),
            listOf("op"),
        ),
    )

    override fun run(args: JSONObject): String {
        val today = LocalDate.now()
        return when (args.optString("op")) {
            "until" -> {
                val date = LocalDate.parse(args.getString("date"))
                val days = ChronoUnit.DAYS.between(today, date)
                "$days days"
            }
            "add" -> {
                val date = today.plusDays(args.getLong("days"))
                "${date.dayOfWeek} $date"
            }
            "weekday" -> {
                val date = if (args.has("date") && args.optString("date").isNotBlank()) {
                    LocalDate.parse(args.getString("date"))
                } else {
                    today
                }
                date.dayOfWeek.toString()
            }
            else -> "date_math needs op until, add, or weekday"
        }
    }
}

class CalculateTool : Tool {
    override val name = "calculate"
    override fun schema() = functionSchema(
        name,
        "Evaluate an arithmetic expression. Use numbers and + - * / % and parentheses.",
        objectSchema(JSONObject().put("expression", stringProp("For example (2+3)*4")), listOf("expression")),
    )

    override fun run(args: JSONObject): String {
        val expression = args.optString("expression").trim()
        if (expression.isEmpty()) return "calculate needs an expression"
        val value = Expression.evaluate(expression)
        return if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
    }
}

class DeviceStatusTool(private val context: Context) : Tool {
    override val name = "device_status"
    override fun schema() = functionSchema(
        name,
        "Battery percent, free storage, and whether the ringer is on.",
        objectSchema(JSONObject()),
    )

    override fun run(args: JSONObject): String {
        val battery = context.getSystemService(BatteryManager::class.java)
            .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val storage = StatFs(context.filesDir.absolutePath).availableBytes / (1024 * 1024)
        val audio = context.getSystemService(AudioManager::class.java)
        val ringer = when (audio.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "silent"
            AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
            else -> "ringing"
        }
        return "Battery $battery percent. Storage $storage MB free. Ringer is $ringer."
    }
}

class AlarmTool(private val context: Context) : Tool {
    override val name = "alarm"
    override fun schema() = functionSchema(
        name,
        "Set an alarm in the system clock.",
        objectSchema(
            JSONObject()
                .put("hour", intProp("Hour from 0 to 23"))
                .put("minute", intProp("Minute from 0 to 59"))
                .put("message", stringProp("Alarm label")),
            listOf("hour", "minute"),
        ),
    )

    override fun run(args: JSONObject): String {
        val hour = args.getInt("hour")
        val minute = args.getInt("minute")
        if (hour !in 0..23 || minute !in 0..59) return "alarm needs a real time"
        val message = args.optString("message").ifBlank { "Alarm" }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_MESSAGE, message)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return "Alarm set for %02d:%02d".format(hour, minute)
    }
}

class TimerTool(private val context: Context) : Tool {
    override val name = "timer"
    override fun schema() = functionSchema(
        name,
        "Start a countdown timer in the system clock.",
        objectSchema(
            JSONObject()
                .put("seconds", intProp("Length of the timer in seconds"))
                .put("message", stringProp("Timer label")),
            listOf("seconds"),
        ),
    )

    override fun run(args: JSONObject): String {
        val seconds = args.getInt("seconds")
        if (seconds <= 0) return "timer needs a positive number of seconds"
        val message = args.optString("message").ifBlank { "Timer" }
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_MESSAGE, message)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return "Timer set for $seconds seconds"
    }
}

class FlashlightTool(private val context: Context) : Tool {
    override val name = "flashlight"
    private var cameraId: String? = null

    override fun schema() = functionSchema(
        name,
        "Turn the flashlight on or off.",
        objectSchema(JSONObject().put("on", boolProp("True to turn the light on")), listOf("on")),
    )

    override fun run(args: JSONObject): String {
        val on = args.getBoolean("on")
        val manager = context.getSystemService(CameraManager::class.java)
        val id = cameraId ?: manager.cameraIdList.firstOrNull { candidate ->
            manager.getCameraCharacteristics(candidate)
                .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "This phone has no flashlight"
        cameraId = id
        manager.setTorchMode(id, on)
        return if (on) "Flashlight on" else "Flashlight off"
    }
}

class VolumeTool(private val context: Context) : Tool {
    override val name = "volume"
    override fun schema() = functionSchema(
        name,
        "Change media volume. direction is up, down, mute, or unmute. level is optional, from 0 to 100.",
        objectSchema(
            JSONObject()
                .put("direction", stringProp("up, down, mute, or unmute"))
                .put("level", intProp("Optional media volume from 0 to 100")),
        ),
    )

    override fun run(args: JSONObject): String {
        val audio = context.getSystemService(AudioManager::class.java)
        val stream = AudioManager.STREAM_MUSIC
        if (args.has("level")) {
            val max = audio.getStreamMaxVolume(stream)
            val level = args.getInt("level").coerceIn(0, 100)
            audio.setStreamVolume(stream, (level / 100f * max).toInt(), AudioManager.FLAG_SHOW_UI)
            return "Volume set to $level percent"
        }
        val direction = args.optString("direction")
        val adjust = when (direction) {
            "up" -> AudioManager.ADJUST_RAISE
            "down" -> AudioManager.ADJUST_LOWER
            "mute" -> AudioManager.ADJUST_MUTE
            "unmute" -> AudioManager.ADJUST_UNMUTE
            else -> return "volume needs direction up, down, mute, or unmute"
        }
        audio.adjustStreamVolume(stream, adjust, AudioManager.FLAG_SHOW_UI)
        return "Volume $direction"
    }
}

class BrightnessTool(private val context: Context) : Tool {
    override val name = "brightness"
    override fun schema() = functionSchema(
        name,
        "Set the screen brightness from 0 to 100. Needs permission to modify system settings.",
        objectSchema(JSONObject().put("level", intProp("Brightness from 0 to 100")), listOf("level")),
    )

    override fun run(args: JSONObject): String {
        if (!Settings.System.canWrite(context)) {
            return "Brightness needs permission to modify system settings"
        }
        val level = args.getInt("level").coerceIn(0, 100)
        val value = (level / 100f * 255).toInt().coerceIn(1, 255)
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
        return "Brightness set to $level percent"
    }
}

class OpenAppTool(private val context: Context) : Tool {
    override val name = "open_app"
    override fun schema() = functionSchema(
        name,
        "Open an installed app by its name.",
        objectSchema(JSONObject().put("name", stringProp("App name, for example calculator")), listOf("name")),
    )

    @Suppress("DEPRECATION")
    override fun run(args: JSONObject): String {
        val query = args.optString("name").trim()
        if (query.isEmpty()) return "open_app needs an app name"
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = context.packageManager.queryIntentActivities(main, 0)
        val needle = query.lowercase()
        val match = apps.firstOrNull { it.loadLabel(context.packageManager).toString().lowercase() == needle }
            ?: apps.firstOrNull { it.loadLabel(context.packageManager).toString().lowercase().contains(needle) }
            ?: return "No app named $query"
        val info = match.activityInfo
        val launch = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(info.packageName, info.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launch)
        return "Opened ${match.loadLabel(context.packageManager)}"
    }
}

class PlayAudioTool(private val context: Context) : Tool {
    override val name = "play_audio"
    override fun schema() = functionSchema(
        name,
        "Play a song that is already stored on this phone.",
        objectSchema(JSONObject().put("query", stringProp("Song or artist already on the phone")), listOf("query")),
    )

    override fun run(args: JSONObject): String {
        val query = args.optString("query").trim()
        if (query.isEmpty()) return "play_audio needs a song name"
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE)
        val cursor = context.contentResolver.query(
            uri,
            projection,
            "${MediaStore.Audio.Media.TITLE} LIKE ?",
            arrayOf("%$query%"),
            null,
        ) ?: return "Could not read music on this phone"
        cursor.use {
            if (!it.moveToFirst()) return "No downloaded song matches $query"
            val id = it.getLong(0)
            val title = it.getString(1)
            val content = Uri.withAppendedPath(uri, id.toString())
            val view = Intent(Intent.ACTION_VIEW)
                .setDataAndType(content, "audio/*")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(view)
            return "Playing $title"
        }
    }
}
