package com.movtery.zalithlauncher.feature.world

import android.app.ActivityManager
import android.content.Context
import net.kdt.pojavlaunch.services.GameService
import java.io.*
import java.nio.channels.FileChannel
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** No operation mutates the selected world. Restores always create a new world directory. */
object WorldArchives {
    const val PROGRESS_KEY = "prism-world-utilities"
    private const val MAX_ENTRIES = 200_000
    private const val MAX_UNPACKED = 32L * 1024 * 1024 * 1024
    private const val MAX_NAME_BYTES = 160
    private const val BUFFER_SIZE = 64 * 1024
    val storageFolders = linkedMapOf(
        "saves" to "Worlds", "mods" to "Mods", "resourcepacks" to "Resource packs",
        "shaderpacks" to "Shader packs", "screenshots" to "Screenshots", "logs" to "Logs"
    )
    data class Usage(val bytes: Long, val files: Long, val skipped: Long)

    /** Same shared game folder means same world backup collection, even across instances. */
    fun backupDirectory(context: Context, gameDir: File): File {
        val root = File(context.filesDir, "world-backups")
        val key = MessageDigest.getInstance("SHA-256").digest(gameDir.canonicalPath.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        return File(root, key)
    }

    /** Game has its own :game process; the local static GameService flag alone is insufficient. */
    @Suppress("DEPRECATION")
    fun requireGameStopped(context: Context) {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: throw IOException("Cannot check game process")
        val process = context.packageName + ":game"
        val processes = manager.runningAppProcesses ?: throw IOException("Cannot check game process")
        if (GameService.isActive() || processes.any { it.processName == process } ||
            manager.getRunningServices(Int.MAX_VALUE).any { it.process == process }) {
            throw IOException("Minecraft is running. Close it before backing up or restoring a world.")
        }
    }

    private fun directory(file: File, create: Boolean = false): Path {
        val path = file.toPath()
        if (Files.isSymbolicLink(path)) throw IOException("Symbolic link is not a world directory")
        if (create) Files.createDirectories(path)
        if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) throw IOException("Directory unavailable: ${file.name}")
        return path.toRealPath()
    }

    private fun savesPath(gameDir: File, create: Boolean = false): Path =
        directory(File(gameDir.canonicalFile, "saves"), create)

    fun listWorlds(gameDir: File): List<File> = runCatching {
        val saves = savesPath(gameDir)
        Files.newDirectoryStream(saves).use { entries ->
            entries.filter {
                !it.fileName.toString().startsWith(".prism-restore-") &&
                    Files.isDirectory(it, LinkOption.NOFOLLOW_LINKS) &&
                    Files.isRegularFile(it.resolve("level.dat"), LinkOption.NOFOLLOW_LINKS)
            }.map { it.toFile() }.sortedBy { it.name.lowercase(Locale.ROOT) }
        }
    }.getOrDefault(emptyList())

    fun listBackups(backupDir: File): List<File> = runCatching {
        val dir = directory(backupDir)
        Files.newDirectoryStream(dir).use { entries ->
            entries.filter {
                it.fileName.toString().endsWith(".zip", ignoreCase = true) &&
                    Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS)
            }.map { it.toFile() }.sortedWith(compareByDescending<File> { it.lastModified() }.thenBy { it.name })
        }
    }.getOrDefault(emptyList())

    private fun validSegment(value: String): Boolean =
        value.isNotEmpty() && value != "." && value != ".." &&
            value.toByteArray(Charsets.UTF_8).size <= 255 && !value.any { it == ':' || it == '\\' || it == '/' || it.code < 32 }

    internal fun archivePath(name: String): List<String> {
        val clean = name.removeSuffix("/")
        val parts = clean.split('/')
        if (clean.length > 1024 || parts.size > 64 || parts.any { !validSegment(it) })
            throw IOException("Unsafe archive entry")
        return parts
    }

    private fun safeName(value: String): String {
        var result = value.map { if (it == '/' || it == '\\' || it == ':' || it.code < 32) '_' else it }
            .joinToString("").trim().trim('.').ifBlank { "World" }
        while (result.toByteArray(Charsets.UTF_8).size > MAX_NAME_BYTES) result = result.dropLast(1)
        return result.ifBlank { "World" }
    }

    private fun checkWorld(gameDir: File, name: String): Path {
        if (!validSegment(name)) throw IOException("Invalid world folder name")
        val root = savesPath(gameDir)
        val world = root.resolve(name)
        if (!Files.isDirectory(world, LinkOption.NOFOLLOW_LINKS) ||
            !Files.isRegularFile(world.resolve("level.dat"), LinkOption.NOFOLLOW_LINKS))
            throw IOException("World not found or level.dat missing")
        return world
    }

    /** Acquire Minecraft's existing session.lock without creating or changing files. */
    private fun <T> withWorldLock(world: Path, action: () -> T): T {
        val lockPath = world.resolve("session.lock")
        if (!Files.exists(lockPath, LinkOption.NOFOLLOW_LINKS)) return action()
        if (!Files.isRegularFile(lockPath, LinkOption.NOFOLLOW_LINKS)) throw IOException("Unsafe session.lock")
        return FileChannel.open(lockPath, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS).use { channel ->
            val lock = try { channel.tryLock() } catch (_: java.nio.channels.OverlappingFileLockException) { null }
                ?: throw IOException("World is currently open")
            lock.use { action() }
        }
    }

    /** Progress callback can fail the job if the game process appears during copying. */
    fun createBackup(gameDir: File, worldName: String, backupDir: File, ensureIdle: () -> Unit = {}): File {
        ensureIdle()
        val world = checkWorld(gameDir, worldName)
        val dest = directory(backupDir, create = true)
        if (dest.startsWith(world)) throw IOException("Backup folder cannot be inside the world")
        val date = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(Date())
        val finalPath = dest.resolve("${safeName(worldName)}_${date}_${UUID.randomUUID().toString().take(8)}.zip")
        val temp = Files.createTempFile(dest, ".prism-backup-", ".part")
        try {
            withWorldLock(world) {
                val buffer = ByteArray(BUFFER_SIZE)
                var entries = 0
                var storedBytes = 0L
                ZipOutputStream(BufferedOutputStream(Files.newOutputStream(temp))).use { zip ->
                    Files.walkFileTree(world, object : SimpleFileVisitor<Path>() {
                        private fun addEntry(path: Path, folder: Boolean, attrs: BasicFileAttributes) {
                            ensureIdle()
                            if (++entries > MAX_ENTRIES) throw IOException("World contains too many files")
                            val name = world.relativize(path).joinToString("/") { it.toString() }
                            archivePath(name)
                            zip.putNextEntry(ZipEntry(name + if (folder) "/" else "").apply { time = attrs.lastModifiedTime().toMillis() })
                            if (!folder) {
                                Files.newInputStream(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS).use { input ->
                                    while (true) {
                                        val n = input.read(buffer)
                                        if (n < 0) break
                                        storedBytes += n
                                        if (storedBytes > MAX_UNPACKED) throw IOException("World is larger than 32 GiB")
                                        ensureIdle()
                                        zip.write(buffer, 0, n)
                                    }
                                }
                            }
                            zip.closeEntry()
                        }
                        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                            if (dir != world) addEntry(dir, true, attrs)
                            return FileVisitResult.CONTINUE
                        }
                        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                            if (!attrs.isRegularFile) throw IOException("World has a symbolic link or special file")
                            if (file != world.resolve("session.lock")) addEntry(file, false, attrs)
                            return FileVisitResult.CONTINUE
                        }
                    })
                }
                // Validate generated ZIP by reading every entry (ZipInputStream checks CRC).
                verifyZip(temp, ensureIdle)
            }
            ensureIdle()
            Files.move(temp, finalPath)
            return finalPath.toFile()
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    private fun verifyZip(path: Path, ensureIdle: () -> Unit) {
        var foundLevel = false
        var entries = 0
        var total = 0L
        val buffer = ByteArray(BUFFER_SIZE)
        ZipInputStream(BufferedInputStream(Files.newInputStream(path))).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (++entries > MAX_ENTRIES) throw IOException("Too many archive entries")
                archivePath(e.name)
                if (e.name == "level.dat" && !e.isDirectory) foundLevel = true
                while (true) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > MAX_UNPACKED) throw IOException("Archive exceeds 32 GiB")
                    ensureIdle()
                }
                zip.closeEntry()
            }
        }
        if (!foundLevel) throw IOException("Backup has no level.dat")
    }

    /** Own-export format (root level.dat) or a single wrapped Minecraft world. */
    fun restoreCopy(gameDir: File, source: InputStream, requestedName: String, ensureIdle: () -> Unit = {}): File {
        ensureIdle()
        val saves = savesPath(gameDir, create = true)
        val stage = Files.createTempDirectory(saves, ".prism-restore-")
        try {
            val seen = HashSet<String>()
            val buffer = ByteArray(BUFFER_SIZE)
            var total = 0L
            ZipInputStream(BufferedInputStream(source)).use { zip ->
                while (true) {
                    ensureIdle()
                    val e = zip.nextEntry ?: break
                    val parts = archivePath(e.name)
                    val key = parts.joinToString("/")
                    if (!seen.add(key) || seen.size > MAX_ENTRIES) throw IOException("Duplicate or too many archive entries")
                    val target = parts.fold(stage) { p, part -> p.resolve(part) }.normalize()
                    if (!target.startsWith(stage) || target == stage) throw IOException("Unsafe archive entry")
                    // ZIP symlink external attributes are never interpreted: all files use CREATE_NEW.
                    if (e.isDirectory) {
                        ensureSafeDirectories(stage, target)
                        if (zip.read() != -1) throw IOException("Directory archive entry contains data")
                    } else {
                        ensureSafeDirectories(stage, target.parent)
                        Files.newOutputStream(target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS).use { output ->
                            while (true) {
                                val n = zip.read(buffer)
                                if (n < 0) break
                                total += n
                                if (total > MAX_UNPACKED) throw IOException("Archive exceeds 32 GiB")
                                if (!target.startsWith(stage)) throw IOException("Unsafe archive entry")
                                ensureIdle()
                                output.write(buffer, 0, n)
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }

            val world = if (Files.isRegularFile(stage.resolve("level.dat"), LinkOption.NOFOLLOW_LINKS)) stage
            else Files.newDirectoryStream(stage).use { entries ->
                val roots = entries.toList()
                if (roots.size != 1 || !Files.isDirectory(roots[0], LinkOption.NOFOLLOW_LINKS) ||
                    !Files.isRegularFile(roots[0].resolve("level.dat"), LinkOption.NOFOLLOW_LINKS))
                    throw IOException("Archive is not a single Minecraft world")
                roots[0]
            }
            // Never copy stale Minecraft lock files back into a restored world.
            Files.deleteIfExists(world.resolve("session.lock"))
            val base = safeName(requestedName).let { if (it.startsWith(".prism-restore-")) "World copy" else it }
            ensureIdle()
            for (n in 1..10_000) {
                val name = if (n == 1) base else "$base ($n)"
                val target = saves.resolve(name)
                // No REPLACE_EXISTING or ATOMIC_MOVE (whose replacement semantics are implementation-dependent).
                if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) continue
                try {
                    Files.move(world, target)
                    return target.toFile()
                } catch (_: FileAlreadyExistsException) {
                    continue
                }
            }
            throw IOException("Could not allocate unused world folder")
        } finally {
            deleteCreatedTree(stage)
        }
    }

    private fun ensureSafeDirectories(root: Path, target: Path) {
        if (!target.startsWith(root) || !Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS))
            throw IOException("Unsafe restore directory")
        var parent = root
        for (part in root.relativize(target)) {
            if (part.toString().isEmpty()) continue
            parent = parent.resolve(part)
            if (!Files.exists(parent, LinkOption.NOFOLLOW_LINKS)) {
                try { Files.createDirectory(parent) } catch (_: FileAlreadyExistsException) { }
            }
            if (!Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) throw IOException("Unsafe restore destination")
        }
    }

    private fun deleteCreatedTree(root: Path) {
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return
        Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                Files.deleteIfExists(file)
                return FileVisitResult.CONTINUE
            }
            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                if (exc != null) throw exc
                Files.deleteIfExists(dir)
                return FileVisitResult.CONTINUE
            }
        })
    }

    fun usage(file: File): Usage {
        var bytes = 0L
        var files = 0L
        var skipped = 0L
        val path = file.toPath()
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return Usage(0, 0, 0)
        runCatching {
            Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (attrs.isRegularFile) {
                        bytes = if (Long.MAX_VALUE - bytes < attrs.size()) Long.MAX_VALUE else bytes + attrs.size()
                        files++
                    } else skipped++
                    return FileVisitResult.CONTINUE
                }
                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                    skipped++
                    return FileVisitResult.CONTINUE
                }
            })
        }.onFailure { skipped++ }
        return Usage(bytes, files, skipped)
    }
}
