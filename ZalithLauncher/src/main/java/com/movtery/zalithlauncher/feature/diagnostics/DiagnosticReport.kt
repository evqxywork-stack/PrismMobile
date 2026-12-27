package com.movtery.zalithlauncher.feature.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import androidx.core.content.FileProvider
import com.movtery.zalithlauncher.BuildConfig
import com.movtery.zalithlauncher.renderer.Renderers
import com.movtery.zalithlauncher.utils.path.PathManager
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.util.UUID

/** An intentionally selective diagnostic report, not a raw log dump. */
object DiagnosticReport {
    private const val MAX_TAIL_BYTES = 512 * 1024
    private const val MAX_LINES = 2200
    private val secret = Regex("(?i)(access.?token|refresh.?token|client.?secret|authorization|password|passwd|api.?key|session.?id|user.?properties|--username|--uuid|--xuid|--clientid)")
    private val personal = Regex("(?i)(system chat|chat message|\\[chat\\]|\u0000|logged in with entity|joined the game|left the game|setting user:|saving chunks for level|authentication|failed to fetch user properties|msal|realms)")
    private val technical = Regex("(?i)(shader|terrain|vulkan|opengl|zink|sdl3|glsl|mesa|eglbridge|adrenosupp|osmdroid|renderer|graphics backend|graphics device|lwjgl|java version|java runtime|chunk sections ubo|starting integrated minecraft server|loading [0-9]+ chunks|exception|outofmemoryerror|unsupportedclassversionerror|noclassdeffounderror|nosuchmethoderror|modresolution|incompatible mods|missing mandatory|missing or unsupported mandatory|mod loading has failed|no space left on device|enospc|sigsegv|sigabrt|could not reserve enough space|unable to create native thread|checksum mismatch|sslhandshakeexception|unsupported class file major version|native memory allocation|java heap space|GC overhead limit exceeded|disk quota exceeded|missing required|duplicate mods|mixinapplyerror|invalidmixinexception|injectionerror|connection timed out|hash mismatch|invalid CEN header|zip END header not found|fatal signal|VK_ERROR_|EGL_BAD_|SDL_Init failed|\\berror\\b|\\bfatal\\b|\\bcrash\\b|unable to|failed to)")
    private val argvAllow = Regex("^JVMArg:\\s+-D(?:org\\.lwjgl\\.(?:vulkan|opengl|sdl|shaderc|spvc|freetype)\\.libname|org\\.lwjgl\\.system\\.allocator|glfwstub\\.window(?:Width|Height))=")
    private val envAllow = Regex("^Added custom env:\\s+(?:POJAV_RENDERER|DOTCRAFT_MODERN_BACKEND|POJAV_ZINK_PREFER_SYSTEM_DRIVER|SDL3_WINDOW_WIDTH|SDL3_WINDOW_HEIGHT|FORCE_VSYNC|LIBGL_ES)=")
    private val info = Regex("^Info:\\s+(?:Device model|Android version|Architecture|Renderer|Java runtime|Java version|Minecraft version|Launcher version|RAM|Memory):", RegexOption.IGNORE_CASE)
    private val stack = Regex("^\\s*(?:at [A-Za-z0-9_$.]+\\.|Caused by:|Suppressed:|\\.\\.\\. [0-9]+ more)")
    private val email = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val jwt = Regex("(?<![A-Za-z0-9_-])eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}")
    private val uuid = Regex("(?i)\\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\b")
    private val ipv4 = Regex("(?<![0-9])(?:[0-9]{1,3}\\.){3}[0-9]{1,3}(?![0-9])")
    private val url = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)
    private val longHex = Regex("(?i)(?<![0-9a-f])[0-9a-f]{32,}(?![0-9a-f])")
    private val userDir = Regex("/(?:data/(?:user(?:_de)?/\\d+|data)/[^/\\s]+|storage/emulated/\\d+/Android/data/[^/\\s]+|data/app/[^/\\s]+/[^/\\s]+)")

    /** Drop command-line secrets and unrelated chat/account lines before redacting technical text. */
    @JvmStatic
    fun selectTechnicalLines(input: String): String {
        val retained = ArrayList<String>()
        var backendNext = false
        for (original in input.lineSequence()) {
            val line = original.trimEnd()
            if (backendNext) {
                val value = line.removePrefix("JVMArg:").trim()
                if (value in listOf("OPENGL", "VULKAN", "DEFAULT")) retained.add("Graphics API argument: $value")
                backendNext = false
                continue
            }
            if (line.trim() == "JVMArg: --graphicsBackend") {
                backendNext = true
                continue
            }
            if (secret.containsMatchIn(line) || personal.containsMatchIn(line)) continue
            val accepted = when {
                line.startsWith("JVMArg:") -> argvAllow.containsMatchIn(line)
                line.startsWith("Added custom env:") -> envAllow.containsMatchIn(line)
                line.startsWith("Info:") -> info.containsMatchIn(line)
                else -> technical.containsMatchIn(line) || stack.containsMatchIn(line)
            }
            if (!accepted) continue
            val safe = sanitize(line).take(1800)
            if (safe.isNotBlank()) retained.add(safe)
        }
        // Keep the most recent messages, including the world-load failures.
        return retained.takeLast(MAX_LINES).joinToString("\n")
    }

    private fun sanitize(line: String): String {
        // Use explicit placeholders; don't claim arbitrary third-party text is anonymous.
        return longHex.replace(
            uuid.replace(
                ipv4.replace(
                    email.replace(
                        jwt.replace(
                            url.replace(userDir.replace(line, "[app-path]"), "[url]"),
                            "[token]"), "[email]"), "[address]"), "[id]"), "[hex-id]")
    }

    private fun tail(file: File): String? {
        if (!file.isFile || Files.isSymbolicLink(file.toPath())) return null
        return runCatching {
            RandomAccessFile(file, "r").use { input ->
                val length = input.length()
                val start = (length - MAX_TAIL_BYTES).coerceAtLeast(0)
                val bytes = ByteArray((length - start).toInt())
                input.seek(start)
                input.readFully(bytes)
                val text = bytes.toString(Charsets.UTF_8)
                if (start > 0) text.substringAfter('\n', "") else text
            }
        }.getOrNull()
    }

    /** Read a bounded tail through the same technical-line selector used by export. */
    internal fun technicalTail(file: File): String? = tail(file)?.let(::selectTechnicalLines)

    @JvmStatic
    fun deviceSummary(context: Context): String {
        val renderer = runCatching { Renderers.getCurrentRenderer().getRendererName() }.getOrDefault("Not selected")
        val pm = context.packageManager
        val vulkan12 = pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, (1 shl 22) or (2 shl 12))
        val memory = ActivityManager.MemoryInfo()
        runCatching { context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(memory) }
        val free = runCatching { StatFs(context.filesDir.path).availableBytes / 1024 / 1024 }.getOrDefault(0)
        return buildString {
            appendLine("Prism Mobile ${BuildConfig.VERSION_NAME}")
            appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
            appendLine("Renderer selection: $renderer")
            appendLine("Android advertises Vulkan 1.2: $vulkan12")
            appendLine("RAM: ${memory.totalMem / 1024 / 1024} MiB")
            appendLine("Free app storage: $free MiB")
        }.trimEnd()
    }

    @JvmStatic
    fun create(context: Context): File {
        val dir = File(context.cacheDir, "diagnostics").apply { mkdirs() }
        val output = File(dir, "prism-diagnostic-${UUID.randomUUID()}.txt")
        // Read fixed known log locations only, not account files or arbitrary folders.
        val launcherFolder = File(PathManager.DIR_LAUNCHER_LOG)
        val recentLauncher = launcherFolder.listFiles { file ->
            file.isFile && !Files.isSymbolicLink(file.toPath()) &&
                    (file.name == "latestcrash.txt" || (file.name.startsWith("log") && file.name.endsWith(".txt")))
        }.orEmpty().sortedByDescending { it.lastModified() }.take(2)
        val sources = listOf(File(PathManager.DIR_GAME_HOME, "latestlog.txt")) + recentLauncher
        output.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.appendLine("Prism Mobile • technical diagnostic")
            writer.appendLine("Selected technical log lines; known token, account, address and local-path patterns are omitted or redacted.")
            writer.appendLine("Please review before sharing. Full original logs remain on the device.")
            writer.appendLine()
            writer.appendLine(deviceSummary(context))
            for ((i, source) in sources.withIndex()) {
                val content = tail(source) ?: continue
                writer.appendLine()
                writer.appendLine(if (i == 0) "=== Latest Minecraft run ===" else "=== Launcher diagnostic ${i} ===")
                writer.appendLine(selectTechnicalLines(content))
            }
        }
        return output
    }

    @JvmStatic
    fun share(context: Context, report: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".provider", report)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = android.content.ClipData.newRawUri("Prism diagnostic", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, context.getString(com.movtery.zalithlauncher.R.string.prism_safe_diagnostic_title)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }
}
