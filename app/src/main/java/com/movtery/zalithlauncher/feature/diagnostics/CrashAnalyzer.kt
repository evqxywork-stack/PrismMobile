package com.movtery.zalithlauncher.feature.diagnostics

import com.movtery.zalithlauncher.utils.path.PathManager
import java.io.File
import java.nio.file.Files

/** Local, rule-based hints; never alter a game file or report that a crash was fixed. */
object CrashAnalyzer {
    enum class Cause { JAVA_VERSION, HEAP, NATIVE_MEMORY, STORAGE, MISSING_MOD, MOD_CONFLICT, GRAPHICS, NATIVE_CRASH, NETWORK, DAMAGED_FILE, OTHER }
    enum class Confidence { STRONG, POSSIBLE }
    data class Finding(val cause: Cause, val confidence: Confidence, val marker: String, val requiredJava: Int? = null)
    data class SourceResult(val source: Source, val modifiedAt: Long, val findings: List<Finding>, val technicalLinesAvailable: Boolean)
    enum class Source { SELECTED_GAME, SELECTED_CRASH, LAST_GAME_RUN, LAUNCHER_CRASH, LAUNCHER_LOG }
    private data class Rule(val cause: Cause, val confidence: Confidence, val pattern: Regex)
    private fun rule(cause: Cause, confidence: Confidence, pattern: String) = Rule(cause, confidence, Regex(pattern, RegexOption.IGNORE_CASE))
    // Very specific root-cause clues go before symptoms. No generic fatal/error = false certainty.
    private val rules = listOf(
        rule(Cause.JAVA_VERSION, Confidence.STRONG, "UnsupportedClassVersionError|Unsupported class file major version [0-9]+"),
        rule(Cause.HEAP, Confidence.STRONG, "OutOfMemoryError: ?(?:Java heap space|GC overhead limit exceeded|Requested array size exceeds VM limit)|Java heap space|GC overhead limit exceeded"),
        rule(Cause.NATIVE_MEMORY, Confidence.STRONG, "unable to create (?:new )?native thread|could not reserve enough space|Native memory allocation \\(malloc\\) failed|OutOfMemoryError: ?(?:Direct buffer memory|Cannot reserve)"),
        rule(Cause.STORAGE, Confidence.STRONG, "No space left on device|\\bENOSPC\\b|disk quota exceeded"),
        rule(Cause.MISSING_MOD, Confidence.STRONG, "Missing or unsupported mandatory dependencies|missing mandatory dependencies|missing required mod|missing required dependency"),
        rule(Cause.MOD_CONFLICT, Confidence.STRONG, "Incompatible mods found|ModResolutionException|Mod loading has failed|duplicate mod(?:s| id)?|DuplicateModsFoundException"),
        rule(Cause.GRAPHICS, Confidence.STRONG, "GLFW error [0-9]+|VK_ERROR_[A-Z_]+|shader (?:compilation|linking) failed|failed to compile shader|failed to (?:create|initialize) (?:OpenGL|EGL|Vulkan|GLFW|SDL)|EGL_BAD_[A-Z_]+|SDL_Init failed"),
        rule(Cause.NATIVE_CRASH, Confidence.STRONG, "\\bSIGSEGV\\b|\\bSIGABRT\\b|fatal signal [0-9]+"),
        rule(Cause.DAMAGED_FILE, Confidence.POSSIBLE, "ZipException|invalid CEN header|zip END header not found|checksum mismatch|hash mismatch"),
        rule(Cause.NETWORK, Confidence.POSSIBLE, "UnknownHostException|SSLHandshakeException|ConnectException|SocketTimeoutException|connection timed out"),
        rule(Cause.MOD_CONFLICT, Confidence.POSSIBLE, "NoClassDefFoundError|ClassNotFoundException|NoSuchMethodError|MixinApplyError|InvalidMixinException|InjectionError"),
        rule(Cause.HEAP, Confidence.POSSIBLE, "\\bOutOfMemoryError\\b")
    )
    private val javaVersion = Regex("(?i)(?:class file version|class file major version) ([0-9]{2})(?:\\.[0-9]+)?")

    /** Input already selected/redacted through DiagnosticReport; exposed to tests without files. */
    internal fun analyzeTechnical(lines: String): List<Finding> {
        if (lines.isBlank()) return emptyList()
        val found = linkedMapOf<Cause, Finding>()
        for (rule in rules) {
            if (found.containsKey(rule.cause)) continue
            // Last matching line per category, not full raw line. Markers contain fixed technical phrases only.
            val hit = lines.lineSequence().mapNotNull { line -> rule.pattern.find(line)?.let { line to it.value } }.lastOrNull() ?: continue
            val required = if (rule.cause == Cause.JAVA_VERSION) javaVersion.find(hit.first)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { major ->
                // Class-file major versions 49–73 correspond to Java releases 5–29.
                (major - 44).takeIf { it in 5..29 }
            } else null
            found[rule.cause] = Finding(rule.cause, rule.confidence, hit.second, required)
        }
        // Prefer a concrete memory issue over a generic OOM symptom; missing dependency over generic conflict.
        if (found[Cause.NATIVE_MEMORY] != null && found[Cause.HEAP]?.confidence == Confidence.POSSIBLE) found.remove(Cause.HEAP)
        if (found[Cause.MISSING_MOD] != null && found[Cause.MOD_CONFLICT]?.confidence == Confidence.POSSIBLE) found.remove(Cause.MOD_CONFLICT)
        return found.values.take(3)
    }

    /** Root is provided by launcher settings or the selected instance, not a user-entered arbitrary filename. */
    fun inspect(selectedGameDir: File? = null): List<SourceResult> {
        val paths = mutableListOf<Pair<Source, File>>()
        if (selectedGameDir != null) {
            addFile(paths, Source.SELECTED_GAME, File(selectedGameDir, "logs"), "latest.log")
            addNewest(paths, Source.SELECTED_CRASH, File(selectedGameDir, "crash-reports")) { it.startsWith("crash-") && it.endsWith(".txt") }
        }
        addFile(paths, Source.LAST_GAME_RUN, File(PathManager.DIR_GAME_HOME), "latestlog.txt")
        val launcherFolder = runCatching { File(PathManager.DIR_LAUNCHER_LOG) }.getOrNull()
        val fallbackFolder = runCatching { File(PathManager.DIR_DATA) }.getOrNull()
        val crash = listOfNotNull(launcherFolder, fallbackFolder).mapNotNull { fileIn(it, "latestcrash.txt") }.maxByOrNull { it.lastModified() }
        crash?.let { paths.add(Source.LAUNCHER_CRASH to it) }
        launcherFolder?.let { addNewest(paths, Source.LAUNCHER_LOG, it) { name -> name.startsWith("log") && name.endsWith(".txt") } }
        return paths.distinctBy { runCatching { it.second.canonicalPath }.getOrDefault(it.second.absolutePath) }.mapNotNull { (source, file) ->
            val modified = file.lastModified()
            val lines = DiagnosticReport.technicalTail(file) ?: return@mapNotNull null
            SourceResult(source, modified, analyzeTechnical(lines), lines.isNotBlank())
        }.sortedByDescending { it.modifiedAt }
    }

    private fun fileIn(folder: File, name: String): File? = runCatching {
        if (!folder.isDirectory || Files.isSymbolicLink(folder.toPath())) return@runCatching null
        val file = File(folder, name)
        if (!file.isFile || Files.isSymbolicLink(file.toPath()) || file.canonicalFile.parentFile != folder.canonicalFile) null else file
    }.getOrNull()

    private fun addFile(paths: MutableList<Pair<Source, File>>, source: Source, folder: File, name: String) {
        fileIn(folder, name)?.let { paths.add(source to it) }
    }
    private fun addNewest(paths: MutableList<Pair<Source, File>>, source: Source, folder: File, nameFilter: (String) -> Boolean) {
        val latest = runCatching {
            if (!folder.isDirectory || Files.isSymbolicLink(folder.toPath())) return@runCatching null
            Files.newDirectoryStream(folder.toPath()).use { stream ->
                stream.asSequence().take(4096).map { it.fileName.toString() }.filter(nameFilter).mapNotNull { fileIn(folder, it) }.maxByOrNull { it.lastModified() }
            }
        }.getOrNull()
        latest?.let { paths.add(source to it) }
    }
}
