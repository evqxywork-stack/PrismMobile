package com.movtery.zalithlauncher.feature.files

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes
import java.util.Locale

/** File manager operations never escape the locked root, follow symlinks or overwrite an entry. */
object PrismFileOperations {
    enum class Kind { FOLDER, FILE, LINK, OTHER }
    data class Entry(val file: File, val kind: Kind, val size: Long?, val modified: Long)
    data class Listing(val folder: File, val entries: List<Entry>)

    fun root(file: File): Path {
        val path = file.canonicalFile.toPath()
        if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) throw IOException("Root folder unavailable")
        return path
    }

    /** Accept normal paths and '.', but resolve only under the locked canonical root. */
    fun resolve(root: Path, file: File, directory: Boolean = false): Path {
        val candidate = file.toPath().toAbsolutePath().normalize()
        if (!candidate.startsWith(root)) {
            // Android may alias /sdcard to /storage/emulated/0; normalize the known root alias
            // but never normalize symlink children into a different folder.
            val same = runCatching { file.canonicalFile.toPath() }.getOrNull()
            if (same == root && directory) return root
            throw IOException("Path is outside the permitted folder")
        }
        var current = root
        for (part in root.relativize(candidate)) {
            if (part.toString().isBlank()) continue
            current = current.resolve(part)
            if (Files.isSymbolicLink(current)) throw IOException("Symbolic links cannot be opened")
        }
        if (!Files.exists(candidate, LinkOption.NOFOLLOW_LINKS) ||
            directory && !Files.isDirectory(candidate, LinkOption.NOFOLLOW_LINKS))
            throw IOException("Folder or file unavailable")
        return candidate
    }

    fun list(root: Path, folder: File, showFiles: Boolean, showFolders: Boolean): Listing {
        val path = resolve(root, folder, directory = true)
        val items = Files.newDirectoryStream(path).use { entries ->
            entries.mapNotNull { item ->
                val attrs = runCatching { Files.readAttributes(item, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS) }.getOrNull()
                val kind = when {
                    attrs?.isDirectory == true -> Kind.FOLDER
                    attrs?.isRegularFile == true -> Kind.FILE
                    attrs?.isSymbolicLink == true -> Kind.LINK
                    else -> Kind.OTHER
                }
                if ((kind == Kind.FOLDER && !showFolders) || (kind != Kind.FOLDER && !showFiles)) return@mapNotNull null
                Entry(item.toFile(), kind, attrs?.takeIf { it.isRegularFile }?.size(),
                    attrs?.lastModifiedTime()?.toMillis() ?: 0L)
            }.sortedWith(compareBy<Entry> { if (it.kind == Kind.FOLDER) 0 else 1 }
                .thenBy { it.file.name.lowercase(Locale.ROOT) }.thenBy { it.file.name })
        }
        return Listing(path.toFile(), items)
    }

    fun validName(name: String): Boolean = name.isNotBlank() && name != "." && name != ".." &&
        name.toByteArray(Charsets.UTF_8).size <= 255 &&
        !name.any { it.code < 32 || it in "\\/:*?\"<>|" }

    fun relative(root: Path, folder: File): String {
        val current = resolve(root, folder, directory = true)
        return if (current == root) "." else "./" + root.relativize(current).joinToString("/")
    }

    fun createFolder(root: Path, current: File, name: String): File {
        var path = resolve(root, current, directory = true)
        val parts = name.split("/")
        if (parts.any { !validName(it) }) throw IOException("Invalid folder name")
        for ((i, part) in parts.withIndex()) {
            path = path.resolve(part)
            if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                if (i == parts.lastIndex || !Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS))
                    throw IOException("Folder already exists or is inaccessible")
            } else Files.createDirectory(path)
        }
        return path.toFile()
    }

    private fun uniqueTarget(folder: Path, name: String, isDirectory: Boolean): Path {
        if (!validName(name)) throw IOException("Invalid file name")
        val exact = folder.resolve(name)
        if (!Files.exists(exact, LinkOption.NOFOLLOW_LINKS)) return exact
        val dot = if (!isDirectory) name.lastIndexOf('.').takeIf { it > 0 } ?: name.length else name.length
        var base = name.substring(0, dot)
        val ext = name.substring(dot)
        for (n in 1..10000) {
            var candidate = "$base ($n)$ext"
            while (!validName(candidate) && base.isNotEmpty()) {
                base = base.dropLast(1)
                candidate = "$base ($n)$ext"
            }
            if (!validName(candidate)) throw IOException("Cannot allocate file name")
            val target = folder.resolve(candidate)
            if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) return target
        }
        throw IOException("Cannot allocate unused file name")
    }

    /** SAF names are untrusted; never interpret them as a path or replace existing files. */
    fun importFile(root: Path, current: File, name: String, input: InputStream): File {
        val targetFolder = resolve(root, current, directory = true)
        val target = uniqueTarget(targetFolder, name, false)
        val staged = Files.createTempFile(targetFolder, ".prism-import-", ".part")
        try {
            Files.newOutputStream(staged).use { out -> input.copyTo(out) }
            Files.move(staged, target)
            return target.toFile()
        } finally { Files.deleteIfExists(staged) }
    }

    fun rename(root: Path, original: File, name: String): File {
        if (!validName(name)) throw IOException("Invalid file name")
        val path = resolve(root, original)
        if (path == root) throw IOException("Cannot rename root")
        if (path.fileName.toString() == name) return original
        val target = path.parent.resolve(name)
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) throw IOException("File already exists")
        Files.move(path, target)
        return target.toFile()
    }

    /** Copy files/folders with collision-safe names. Moving uses the platform's no-replace
     * rename/move. Cross-device directory moves may be rejected rather than risking deletion. */
    fun paste(destinationRoot: Path, targetDir: File, sourceRoot: File, sources: List<File>, move: Boolean): List<File> {
        val origin = root(sourceRoot)
        val target = resolve(destinationRoot, targetDir, directory = true)
        val selected = sources.distinct().map { resolve(origin, it) }
        if (selected.any { it == origin || it.parent != origin }) throw IOException("Invalid clipboard source")
        if (selected.any { Files.isDirectory(it, LinkOption.NOFOLLOW_LINKS) && target.startsWith(it) })
            throw IOException("Cannot copy or move a folder into itself")
        if (move && selected.any { it.parent == target }) throw IOException("Already in destination folder")
        // Validate every tree before copying or moving any item.
        selected.forEach { validateTree(it) }
        return selected.map { source ->
            val isDir = Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)
            val dest = uniqueTarget(target, source.fileName.toString(), isDir)
            if (move) {
                Files.move(source, dest)
            } else if (isDir) {
                val staged = Files.createTempDirectory(target, ".prism-copy-")
                try {
                    Files.walkFileTree(source, object : SimpleFileVisitor<Path>() {
                        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                            if (dir != source) Files.createDirectory(staged.resolve(source.relativize(dir)))
                            return FileVisitResult.CONTINUE
                        }
                        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                            if (!attrs.isRegularFile) throw IOException("Symbolic link or special file")
                            Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS).use { input ->
                                Files.newOutputStream(staged.resolve(source.relativize(file)), StandardOpenOption.CREATE_NEW,
                                    StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS).use { input.copyTo(it) }
                            }
                            return FileVisitResult.CONTINUE
                        }
                    })
                    Files.move(staged, dest)
                } finally { deleteTreeIfPresent(staged) }
            } else {
                val staged = Files.createTempFile(target, ".prism-copy-", ".part")
                try {
                    Files.newInputStream(source, LinkOption.NOFOLLOW_LINKS).use { input ->
                        Files.newOutputStream(staged).use { input.copyTo(it) }
                    }
                    Files.move(staged, dest)
                } finally { Files.deleteIfExists(staged) }
            }
            dest.toFile()
        }
    }

    private fun validateTree(path: Path) {
        Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (!attrs.isRegularFile) throw IOException("Symbolic link or special file")
                return FileVisitResult.CONTINUE
            }
        })
    }

    /** Delete only explicitly selected entries; symlinks inside a selected folder are removed
     * as links, not followed. Call after the visible delete confirmation. */
    fun delete(root: Path, selections: List<File>) {
        val paths = selections.distinct().map { resolve(root, it) }
        if (paths.any { it == root }) throw IOException("Cannot delete root")
        paths.forEach { deleteTreeIfPresent(it) }
    }

    private fun deleteTreeIfPresent(path: Path) {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return
        Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                Files.delete(file)
                return FileVisitResult.CONTINUE
            }
            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                if (exc != null) throw exc
                Files.delete(dir)
                return FileVisitResult.CONTINUE
            }
        })
    }
}
