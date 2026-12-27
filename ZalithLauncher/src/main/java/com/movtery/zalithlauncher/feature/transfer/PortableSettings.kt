package com.movtery.zalithlauncher.feature.transfer

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.movtery.zalithlauncher.setting.Settings
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** No broad settings-file copy: only explicitly validated, device-independent preferences. */
object PortableSettings {
    const val FORMAT = "prism-mobile-settings-v1"
    private const val MAX_SIZE = 64 * 1024
    private data class Rule(val default: String, val valid: (String) -> Boolean)
    private fun boolean(default: Boolean) = Rule(default.toString()) { it == "true" || it == "false" }
    private fun integer(default: Int, range: IntRange) = Rule(default.toString()) { it.toIntOrNull()?.let { n -> n in range } == true }
    private fun choice(default: String, vararg choices: String) = Rule(default) { it in choices }
    private val rules = linkedMapOf(
        "disableGestures" to boolean(false), "disableDoubleTap" to boolean(false),
        "timeLongPressTrigger" to integer(300, 100..1500), "buttonscale" to integer(100, 25..200),
        "buttonAllCaps" to boolean(false), "mousescale" to integer(100, 25..200),
        "mousespeed" to integer(100, 10..500), "mouse_start" to boolean(true),
        "enableGyro" to boolean(false), "gyroSensitivity" to integer(100, 10..500),
        "gyroSampleRate" to integer(16, 5..200), "gyroSmoothing" to boolean(true),
        "gyroInvertX" to boolean(false), "gyroInvertY" to boolean(false),
        "prism_pointer_axis_x" to integer(100, 25..200), "prism_pointer_axis_y" to integer(100, 25..200),
        "prism_gyro_axis_x" to integer(100, 25..200), "prism_gyro_axis_y" to integer(100, 25..200),
        "prism_gyro_deadzone" to integer(100, 25..300),
        "gamepad_deadzone_scale" to integer(100, 0..200), "gameMenuAlpha" to integer(100, 15..100),
        "gameMenuIcon" to choice("gear", "gear", "prism"), "gameMenuIconSize" to integer(32, 24..72),
        "gameMenuShowMemory" to boolean(false), "gameMenuShowFPS" to boolean(false),
        "gameMenuInfoRefreshRate" to integer(1000, 250..5000),
        "prism_monitor_enabled" to boolean(false), "prism_monitor_graph" to boolean(true),
        "prism_monitor_memory" to boolean(true), "prism_monitor_temperature" to boolean(true),
        "prism_monitor_interval_ms" to choice("500", "500", "1000", "2000"),
        "prism_monitor_scale_percent" to Rule("100") { it.toIntOrNull()?.let { n -> n in 50..150 && n % 10 == 0 } == true },
        "prism_monitor_compact" to boolean(false), "prism_monitor_opacity" to integer(100, 20..100),
        "prism_monitor_position_x" to integer(1000, 0..1000), "prism_monitor_position_y" to integer(0, 0..1000),
        "animation" to boolean(true), "animationSpeed" to integer(600, 0..2000),
        "pageOpacity" to integer(100, 20..100), "buttonSnapping" to boolean(true),
        "buttonSnappingDistance" to integer(8, 1..64)
    )
    private fun readCurrent(key: String) = rules.getValue(key).let { rule ->
        Settings.Manager.getValue(key, rule.default) { it.takeIf(rule.valid) }
    }
    fun snapshot(): Map<String, String> = rules.keys.associateWith(::readCurrent)

    fun write(dest: OutputStream, values: Map<String, String> = snapshot()) {
        val safe = validate(values)
        val root = JsonObject().apply {
            addProperty("format", FORMAT)
            add("settings", JsonObject().apply { safe.forEach { (key, value) -> addProperty(key, value) } })
        }
        dest.write(root.toString().toByteArray(Charsets.UTF_8))
    }

    private fun validate(values: Map<String, String>): Map<String, String> {
        if (values.isEmpty() || values.size > rules.size) throw IOException("No supported settings")
        return values.toMap().also { it.forEach { (key, value) ->
            if (rules[key]?.valid?.invoke(value) != true) throw IOException("Unsupported or invalid portable setting")
        } }
    }

    fun read(source: InputStream): Map<String, String> {
        val b = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        var total = 0
        while (true) {
            val n = source.read(buffer)
            if (n < 0) break
            total += n
            if (total > MAX_SIZE) throw IOException("Settings document too large")
            b.write(buffer, 0, n)
        }
        val values = try {
            val obj = JsonParser.parseString(b.toString("UTF-8")).asJsonObject
            if (obj.get("format")?.asString != FORMAT) throw IOException("Unsupported settings format")
            obj.getAsJsonObject("settings").entrySet().associate { (key, value) ->
                if (!value.isJsonPrimitive || !value.asJsonPrimitive.isString) throw IOException("Invalid settings value")
                key to value.asString
            }
        } catch (e: Exception) { throw IOException("Invalid portable settings document", e) }
        return validate(values)
    }

    /** Called only after explicit user confirmation. Unknown/sensitive values are never written. */
    fun apply(values: Map<String, String>) {
        val checked = validate(values)
        val builder = Settings.Manager.SettingBuilder()
        checked.forEach { (key, value) -> builder.put(key, value) }
        builder.save()
        Settings.refreshSettings()
        if (checked.any { (key, value) -> readCurrent(key) != value }) throw IOException("Could not save transferred settings")
    }
}
