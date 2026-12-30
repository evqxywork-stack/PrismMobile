package com.movtery.zalithlauncher.feature.version

import java.io.File
import java.io.IOException
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes

/** Creates a fresh, isolated instance; never changes the source and never overwrites a destination. */
object PrismInstanceClone {
    enum class Part(val files: List<String>) {
        SETTINGS(listOf("options.txt", "optionsof.txt", "optionsshaders.txt")),
        MODS(listOf("mods", "config", "defaultconfigs", "kubejs", "scripts")),
        RESOURCE_PACKS(listOf("resourcepacks")),
        SHADER_PACKS(listOf("shaderpacks")),
        WORLDS(listOf("saves")),
        SERVERS(listOf("servers.dat", "servers.dat_old")),
        SCREENSHOTS(listOf("screenshots")),
        NOTES(emptyList())
    }

    data class Options(
        val parts: Set<Part>,
        val preserveProfile: Boolean = true,
        val fullIsolatedFolder: Boolean = false
    )

    fun validateName(name: String): Boolean =
        name.isNotBlank() && name == name.trim() && name !in setOf(".", "..") &&
            name.toByteArray(Charsets.UTF_8).size <= 160 &&
            name.none { it in "/\\:*?\"<>|" || it.code < 32 }

    /** Caller must check that the source game is stopped before copying. */
    @JvmStatic
    @Throws(IOException::class)
    fun copy(source: Version, name: String, options: Options): File {
        require(validateName(name)) { "Invalid instance name" }
        val root = File(source.getVersionsFolder()).toPath().toRealPath()
        val src = source.getVersionPath().toPath()
        if (Files.isSymbolicLink(src) || src.toRealPath().parent != root)
            throw IOException("Instance is not a direct child of the version directory")
        val original = src.toRealPath()
        val destination = root.resolve(name)
        if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) throw FileAlreadyExistsException(destination.toString())
        if (options.fullIsolatedFolder && !source.isIsolation()) throw IOException("Full clone requires an isolated source")
        val oldName = source.getVersionName()
        val base = original.resolve("$oldName.json")
        if (!Files.isRegularFile(base, LinkOption.NOFOLLOW_LINKS))
            throw IOException("Missing instance JSON")

        val stage = Files.createTempDirectory(root, ".prism-clone-")
        var count = 0
        fun counted() {
            if (++count > 300_000) throw IOException("Too many files in the instance")
            if (Thread.currentThread().isInterrupted) throw InterruptedException("Instance copy cancelled")
        }
        fun copyItem(from: Path, to: Path) {
            if (!Files.exists(from, LinkOption.NOFOLLOW_LINKS)) return
            if (Files.isSymbolicLink(from)) throw IOException("Linked files are not copied: ${from.fileName}")
            if (Files.isRegularFile(from, LinkOption.NOFOLLOW_LINKS)) {
                counted()
                Files.createDirectories(to.parent)
                Files.copy(from, to)
                return
            }
            if (!Files.isDirectory(from, LinkOption.NOFOLLOW_LINKS))
                throw IOException("Not a regular file or folder: ${from.fileName}")
            Files.walkFileTree(from, object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    counted()
                    Files.createDirectories(to.resolve(from.relativize(dir)))
                    return FileVisitResult.CONTINUE
                }
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    counted()
                    if (!attrs.isRegularFile || attrs.isSymbolicLink) throw IOException("Linked or special file: ${file.fileName}")
                    Files.copy(file, to.resolve(from.relativize(file)))
                    return FileVisitResult.CONTINUE
                }
            })
        }
        try {
            // New filename references follow existing Zalith copy semantics (JSON internal IDs unchanged).
            copyItem(base, stage.resolve("$name.json"))
            copyItem(original.resolve("$oldName.jar"), stage.resolve("$name.jar"))

            val metaName = VersionsManager.getZalithVersionPath(source).name
            val meta = original.resolve(metaName)
            if (options.fullIsolatedFolder) {
                Files.newDirectoryStream(original).use { contents ->
                    contents.forEach { child ->
                        val key = child.fileName.toString()
                        if (key !in setOf("$oldName.json","$oldName.jar",metaName) && !key.startsWith(".prism-clone-"))
                            copyItem(child, stage.resolve(key))
                    }
                }
            } else {
                val selected = options.parts.flatMap { it.files }.distinct()
                if (selected.isNotEmpty()) {
                    val gamePath = source.getGameDir().toPath()
                    if (Files.exists(gamePath, LinkOption.NOFOLLOW_LINKS)) {
                        val gameDir = gamePath.toRealPath()
                        if (!Files.isDirectory(gameDir, LinkOption.NOFOLLOW_LINKS))
                            throw IOException("Game folder is unavailable")
                        selected.forEach { key -> copyItem(gameDir.resolve(key), stage.resolve(key)) }
                    }
                }
                if (Part.NOTES in options.parts)
                    copyItem(original.resolve("dotcraft-notes.txt"),stage.resolve("dotcraft-notes.txt"))
            }
            // Only known launcher metadata is copied, never stale per-instance journals/logs.
            listOf("VersionInfo.json","VersionIcon.png").forEach { key ->
                copyItem(meta.resolve(key),stage.resolve(metaName).resolve(key))
            }
            val config = if (options.preserveProfile) source.getVersionConfig().copy() else VersionConfig(stage.toFile())
            config.setVersionPath(destination.toFile())
            config.setIsolationType(VersionConfig.IsolationType.ENABLE)
            config.setCustomPath("")
            // Write the final path into the staged config before publishing the directory.
            val metadata = stage.resolve(metaName)
            Files.createDirectories(metadata)
            Files.write(metadata.resolve("VersionConfig.json"), net.kdt.pojavlaunch.Tools.GLOBAL_GSON.toJson(config).toByteArray(Charsets.UTF_8))
            // No REPLACE_EXISTING: a destination raced into existence must never be replaced.
            Files.move(stage,destination)
            return destination.toFile()
        } finally {
            if (Files.exists(stage, LinkOption.NOFOLLOW_LINKS)) {
                Files.walk(stage).use { tree -> tree.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
            }
        }
    }
}
