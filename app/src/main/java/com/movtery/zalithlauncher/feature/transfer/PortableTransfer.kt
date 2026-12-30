package com.movtery.zalithlauncher.feature.transfer

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.*
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A deliberately narrow portable archive format, not a backup of private app data. */
object PortableTransfer {
    const val FORMAT = "prism-mobile-instance-v1"
    private const val MANIFEST = "prism-transfer.json"
    private const val END = "prism-transfer.complete"
    private const val MAX_ENTRIES = 200_000
    private const val MAX_TOTAL = 32L * 1024 * 1024 * 1024
    private const val MAX_METADATA = 8L * 1024 * 1024
    private const val MAX_CONTROL = 16L * 1024
    private val regularFolders = setOf("mods", "resourcepacks", "shaderpacks", "saves")
    private val configFolders = setOf("config", "defaultconfigs", "kubejs", "scripts")
    private val forbiddenNames = setOf("accounts", "account.json", "accounts.json", "launcher_accounts.json",
        "launcher_profiles.json", "launcher_settings.json", "auth.json", "authlib-injector", "tokens.json",
        "token.json", "access_token", "refresh_token", "credentials", "credentials.json", "secrets",
        "secrets.json", "apikey", "apikeys", "apikey.txt", "api_key", ".env", "session.lock")
    data class Source(val name: String, val version: File, val game: File, val includeWorlds: Boolean = true,
                      val includeConfig: Boolean = false, val graphicsProfile: String = "", val controlLayout: ByteArray? = null)
    data class Imported(val name: String, val directory: File, val files: Int)

    /** EXACT keeps the old behaviour; AVAILABLE never overwrites; SNAPSHOT_COPY always creates a fresh rollback instance. */
    enum class NameMode { EXACT, AVAILABLE, SNAPSHOT_COPY }

    private fun fail(message: String): Nothing = throw IOException(message)
    private fun validSegment(value: String) = value.isNotBlank() && value != "." && value != ".." &&
        value.toByteArray(Charsets.UTF_8).size <= 255 && value.none { it.code < 32 || it in "\\/:\u007f" }

    private fun validName(value: String) = validSegment(value) && !value.startsWith('.') &&
        value.toByteArray(Charsets.UTF_8).size <= 180

    private fun parts(path: String): List<String> = path.split('/').also {
        if (path.length > 2048 || it.size > 64 || it.any { p -> !validSegment(p) }) fail("Unsafe archive path")
    }

    private fun isForbidden(p: String): Boolean {
        val n = p.lowercase(Locale.ROOT)
        return n in forbiddenNames || n.endsWith(".keystore") || n.endsWith(".jks") ||
            n.endsWith(".pem") || n.endsWith(".key") || n.endsWith(".p12") ||
            n.contains("access_token") || n.contains("refresh_token") || n.startsWith("credentials.") ||
            n.startsWith("secrets.") || n.startsWith("token.") || n.startsWith(".env.")
    }

    private fun validPayload(path: List<String>, name: String, worlds: Boolean, configs: Boolean): Boolean {
        if (path.any(::isForbidden)) return false
        if (path.size == 1) return path[0] == "$name.json" || path[0] == "$name.jar" || path[0] == "options.txt"
        if (path == listOf("DotCraft", "VersionIcon.png") || path == listOf("DotCraft", "PortableControl.json")) return true
        val top = path.first()
        return (top in regularFolders && (top != "saves" || worlds)) || (configs && top in configFolders)
    }

    private fun root(file: File, create: Boolean = false): Path {
        val p = file.toPath()
        if (Files.isSymbolicLink(p)) fail("Linked storage is not supported")
        if (create) Files.createDirectories(p)
        if (!Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) fail("Storage unavailable")
        return p.toRealPath()
    }

    private fun copy(input: InputStream, output: OutputStream, limit: Long, ensureIdle: () -> Unit): Long {
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (n == 0) continue
            if (n.toLong() > limit - total) fail("Archive exceeds transfer limit")
            output.write(buf, 0, n)
            total += n
            ensureIdle()
        }
        return total
    }

    private fun bytes(input: InputStream, limit: Long): ByteArray = ByteArrayOutputStream().use {
        copy(input, it, limit) {}
        it.toByteArray()
    }

    private fun metadata(text: ByteArray): JsonObject = try {
        JsonParser.parseString(text.toString(Charsets.UTF_8)).asJsonObject
    } catch (e: Exception) { throw IOException("Invalid transfer metadata", e) }

    private fun JsonObject.string(key: String) = get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
    private fun JsonObject.bool(key: String) = get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean
    private fun JsonObject.integer(key: String) = get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asString?.toIntOrNull()

    private fun verifyVersion(input: InputStream) {
        val j = metadata(bytes(input, MAX_METADATA))
        val id = j.string("id")
        if (id == null || !validName(id)) fail("Invalid Minecraft version manifest")
        for (field in listOf("inheritsFrom", "jar", "assets")) {
            if (j.has(field) && !j.get(field).isJsonNull && j.string(field)?.let(::validName) != true) fail("Unsafe version reference")
        }
        val libs = j.get("libraries")
        if (libs != null && !libs.isJsonNull) {
            if (!libs.isJsonArray || libs.asJsonArray.size() > 20000) fail("Invalid libraries list")
            for (lib in libs.asJsonArray) {
                val name = if (lib.isJsonObject) lib.asJsonObject.string("name") else null
                if (name == null || name.length > 512 || name.split(':').size !in 3..4 ||
                    name.split(':').any { !validSegment(it) || it.contains("..") }) fail("Unsafe library reference")
                val downloads = lib.asJsonObject.get("downloads")
                if (downloads?.isJsonObject == true) {
                    fun checkArtifact(a: com.google.gson.JsonElement?) {
                        if (a?.isJsonObject == true) a.asJsonObject.string("path")?.let { parts(it) }
                    }
                    checkArtifact(downloads.asJsonObject.get("artifact"))
                    val classifiers = downloads.asJsonObject.get("classifiers")
                    if (classifiers?.isJsonObject == true) classifiers.asJsonObject.entrySet().forEach { checkArtifact(it.value) }
                }
            }
        }
    }

    /** Only selected Minecraft preferences; no server address, access tokens or account names. */
    private fun portableOptions(file: Path): ByteArray {
        val allowed = setOf("lang", "renderDistance", "simulationDistance", "maxFps", "enableVsync",
            "fancyGraphics", "graphicsMode", "graphicsPreset", "ao", "clouds", "renderClouds", "particles",
            "entityShadows", "entityDistanceScaling", "biomeBlendRadius", "fov", "gamma", "guiScale",
            "soundCategory_master", "soundCategory_music", "soundCategory_record", "soundCategory_weather",
            "soundCategory_block", "soundCategory_hostile", "soundCategory_neutral", "soundCategory_player",
            "soundCategory_ambient", "soundCategory_voice", "mouseSensitivity", "invertYMouse")
        return Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS).use { stream ->
            bytes(stream, MAX_METADATA).toString(Charsets.UTF_8).lineSequence().filter {
                val separator = it.indexOf(':')
                separator > 0 && it.substring(0, separator) in allowed &&
                    it.substring(separator + 1).matches(Regex("[a-zA-Z0-9_.+-]{1,48}"))
            }.joinToString("\n", postfix = "\n").toByteArray(Charsets.UTF_8)
        }
    }

    fun export(source: Source, dest: OutputStream, ensureIdle: () -> Unit = {}): Int {
        if (!validName(source.name)) fail("Invalid instance name")
        val version = root(source.version)
        val game = root(source.game)
        val manifest = version.resolve("${source.name}.json")
        if (!Files.isRegularFile(manifest, LinkOption.NOFOLLOW_LINKS)) fail("Missing version JSON")
        Files.newInputStream(manifest, LinkOption.NOFOLLOW_LINKS).use(::verifyVersion)
        val info = JsonObject().apply {
            addProperty("format", FORMAT); addProperty("name", source.name)
            addProperty("worlds", source.includeWorlds); addProperty("configs", source.includeConfig)
            if (source.graphicsProfile in setOf("off", "balanced", "maximum", "quality")) addProperty("graphicsProfile", source.graphicsProfile)
        }
        var files = 0
        var total = 0L
        ensureIdle()
        ZipOutputStream(BufferedOutputStream(dest)).use { zip ->
            fun writeBytes(name: String, value: ByteArray) {
                zip.putNextEntry(ZipEntry(name)); zip.write(value); zip.closeEntry()
            }
            writeBytes(MANIFEST, info.toString().toByteArray(Charsets.UTF_8))
            fun add(path: Path, rel: String) {
                ensureIdle()
                if (++files > MAX_ENTRIES) fail("Too many files")
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || path.toRealPath() != path.toAbsolutePath().normalize()) fail("Unsupported linked file")
                zip.putNextEntry(ZipEntry("instance/$rel"))
                if (rel == "options.txt") {
                    val value = portableOptions(path)
                    if (value.size > MAX_TOTAL - total) fail("Transfer too large")
                    zip.write(value); total += value.size
                } else {
                    Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS).use {
                        val limit = if (rel == "${source.name}.json") MAX_METADATA else MAX_TOTAL
                        total += copy(it, zip, minOf(MAX_TOTAL - total, limit), ensureIdle)
                    }
                }
                zip.closeEntry()
            }
            add(manifest, "${source.name}.json")
            fun optional(file: Path, rel: String) {
                if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) add(file, rel)
            }
            optional(version.resolve("${source.name}.jar"), "${source.name}.jar")
            optional(version.resolve("DotCraft/VersionIcon.png"), "DotCraft/VersionIcon.png")
            optional(game.resolve("options.txt"), "options.txt")
            source.controlLayout?.let { control ->
                if (control.isEmpty() || control.size > 2 * 1024 * 1024 || ++files > MAX_ENTRIES ||
                    control.size.toLong() > MAX_TOTAL - total) fail("Invalid or oversized control layout")
                writeBytes("instance/DotCraft/PortableControl.json", control)
                total += control.size
            }
            (regularFolders + if (source.includeConfig) configFolders else emptySet()).forEach { folder ->
                if (folder == "saves" && !source.includeWorlds) return@forEach
                val dir = game.resolve(folder)
                if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) return@forEach
                if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) fail("Linked content folder")
                Files.walkFileTree(dir, object : SimpleFileVisitor<Path>() {
                    override fun preVisitDirectory(d: Path, attrs: BasicFileAttributes): FileVisitResult {
                        ensureIdle()
                        val ps = parts(game.relativize(d).joinToString("/") { it.toString() })
                        if (ps.any(::isForbidden)) return FileVisitResult.SKIP_SUBTREE
                        return FileVisitResult.CONTINUE
                    }
                    override fun visitFile(f: Path, attrs: BasicFileAttributes): FileVisitResult {
                        val rel = game.relativize(f).joinToString("/") { it.toString() }
                        if (validPayload(parts(rel), source.name, source.includeWorlds, source.includeConfig)) {
                            if (!attrs.isRegularFile) fail("Linked file in content")
                            add(f, rel)
                        }
                        return FileVisitResult.CONTINUE
                    }
                })
            }
            // Required final marker rejects incomplete SAF writes and interrupted streams.
            writeBytes(END, files.toString().toByteArray(Charsets.UTF_8))
            ensureIdle()
        }
        return files
    }

    private fun destinationName(home: Path, original: String, mode: NameMode): String {
        val existing = Files.newDirectoryStream(home).use { entries ->
            entries.map { it.fileName.toString().lowercase(Locale.ROOT) }.toHashSet()
        }
        fun available(name: String) = name.lowercase(Locale.ROOT) !in existing &&
            !Files.exists(home.resolve(name), LinkOption.NOFOLLOW_LINKS)
        if (mode != NameMode.SNAPSHOT_COPY && available(original)) return original
        if (mode == NameMode.EXACT) fail("An instance with this name already exists")
        val tag = if (mode == NameMode.SNAPSHOT_COPY) " - snapshot" else ""
        for (number in if (mode == NameMode.SNAPSHOT_COPY) 1..10000 else 2..10000) {
            val suffix = tag + if (number == 1) "" else " ($number)"
            var base = original
            while ((base + suffix).toByteArray(Charsets.UTF_8).size > 180) {
                base = base.dropLast(Character.charCount(base.codePointBefore(base.length)))
            }
            val candidate = base.trimEnd() + suffix
            if (validName(candidate) && available(candidate)) return candidate
        }
        fail("Could not find an available instance name")
    }

    fun importCopy(versions: File, source: InputStream, ensureIdle: () -> Unit = {},
                   nameMode: NameMode = NameMode.EXACT,
                   installControl: ((String, ByteArray) -> File)? = null): Imported {
        val home = root(versions, create = true)
        ensureIdle()
        ZipInputStream(BufferedInputStream(source)).use { zip ->
            val first = zip.nextEntry ?: fail("Empty transfer")
            if (first.name != MANIFEST || first.isDirectory) fail("Not a Prism Mobile instance archive")
            val manifest = metadata(bytes(zip, MAX_CONTROL))
            zip.closeEntry()
            if (manifest.string("format") != FORMAT) fail("Unsupported transfer format")
            val name = manifest.string("name")?.takeIf(::validName) ?: fail("Invalid instance name")
            val worlds = manifest.bool("worlds") ?: fail("Missing worlds setting")
            val configs = manifest.bool("configs") ?: fail("Missing config setting")
            val newName = destinationName(home, name, nameMode)
            val target = home.resolve(newName)
            val stage = Files.createTempDirectory(home, ".prism-transfer-")
            var installed = false
            var savedControl: File? = null
            try {
                val seen = hashSetOf<String>()
                var total = 0L
                var complete = false
                while (true) {
                    ensureIdle()
                    val entry = zip.nextEntry ?: break
                    if (complete) fail("Unexpected entry after completion marker")
                    if (entry.name == END && !entry.isDirectory) {
                        val marker = bytes(zip, 32).toString(Charsets.UTF_8).toIntOrNull()
                        if (marker != seen.size) fail("Incomplete transfer")
                        complete = true
                    } else {
                        if (entry.isDirectory || !entry.name.startsWith("instance/")) fail("Unexpected transfer entry")
                        val relative = entry.name.removePrefix("instance/")
                        val ps = parts(relative)
                        if (!validPayload(ps, name, worlds, configs)) fail("Unsupported or sensitive transfer content")
                        if (!seen.add(relative.lowercase(Locale.ROOT)) || seen.size > MAX_ENTRIES) fail("Duplicate or too many entries")
                        val output = stage.resolve(relative).normalize()
                        if (!output.startsWith(stage)) fail("Unsafe output path")
                        Files.createDirectories(output.parent)
                        val limit = when(relative) {
                            "$name.json", "options.txt" -> MAX_METADATA
                            "DotCraft/PortableControl.json" -> 2L * 1024 * 1024
                            else -> MAX_TOTAL
                        }
                        Files.newOutputStream(output, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use {
                            total += copy(zip, it, minOf(MAX_TOTAL - total, limit), ensureIdle)
                        }
                    }
                    zip.closeEntry()
                }
                if (!complete) fail("Transfer is incomplete")
                val version = stage.resolve("$name.json")
                if (!Files.isRegularFile(version, LinkOption.NOFOLLOW_LINKS)) fail("Missing version manifest")
                Files.newInputStream(version).use(::verifyVersion)
                // Zalith uses the folder name for its JSON/JAR filenames, but Minecraft metadata
                // retains its internal id/inheritance. Never publish an incompletely renamed instance.
                if (newName != name) {
                    Files.move(version, stage.resolve("$newName.json"))
                    val jar = stage.resolve("$name.jar")
                    if (Files.exists(jar, LinkOption.NOFOLLOW_LINKS)) Files.move(jar, stage.resolve("$newName.jar"))
                }
                // Apply the same preference whitelist to externally supplied archives too.
                val options = stage.resolve("options.txt")
                if (Files.exists(options)) Files.write(options, portableOptions(options), StandardOpenOption.TRUNCATE_EXISTING)
                val launcher = stage.resolve("DotCraft")
                Files.createDirectories(launcher)
                val control = launcher.resolve("PortableControl.json")
                if (Files.exists(control)) {
                    val installer = installControl ?: fail("This transfer contains a control layout; a layout importer is required")
                    savedControl = installer(newName, Files.newInputStream(control).use { bytes(it, 2L * 1024 * 1024) })
                    Files.delete(control)
                }
                val config = JsonObject().apply {
                    addProperty("isolationType", "ENABLE")
                    savedControl?.let { addProperty("control", it.name) }
                    manifest.string("graphicsProfile")?.takeIf { it in setOf("off", "balanced", "maximum", "quality") }
                        ?.let { addProperty("graphicsProfile", it) }
                }
                Files.write(launcher.resolve("VersionConfig.json"), config.toString().toByteArray(Charsets.UTF_8), StandardOpenOption.CREATE_NEW)
                ensureIdle()
                // Same-volume rename, no replacement of an existing instance.
                Files.move(stage, target)
                installed = true
                return Imported(newName, target.toFile(), seen.size)
            } finally {
                if (!installed) {
                    stage.toFile().deleteRecursively()
                    savedControl?.delete()
                }
            }
        }
    }
}
