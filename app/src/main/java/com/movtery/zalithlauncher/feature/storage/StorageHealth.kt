package com.movtery.zalithlauncher.feature.storage

import java.io.File
import java.io.IOException
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes

/** Logical usage of only reproducible launcher cache files. Never enumerate user content. */
object StorageHealth {
    const val PROGRESS_KEY = "prism-storage-health"
    private const val MAX_ENTRIES = 100_000
    private const val MAX_DEPTH = 24

    enum class Category(internal val folder: String) {
        LOADER_METADATA("string_cache"),
        ADDON_METADATA("addons_info_cache"),
        EXTRACTED_NATIVE_LIBRARIES("natives"),
        LWJGL_TEMP("lwjgl-extract")
    }

    internal data class Entry(val path: Path, val bytes: Long, val modified: java.nio.file.attribute.FileTime, val key: Any?)
    class Usage internal constructor(
        internal val entries: List<Entry>,
        val skipped: Int,
        val incomplete: Boolean
    ) {
        val bytes: Long = entries.fold(0L) { total, entry -> saturatingAdd(total, entry.bytes) }
        val files: Int = entries.size
    }
    class Snapshot internal constructor(internal val root: Path, val categories: Map<Category, Usage>)
    data class CleanupResult(val bytes: Long, val files: Int, val skipped: Int, val stopped: Boolean)

    private fun saturatingAdd(a: Long, b: Long): Long = if (Long.MAX_VALUE - a < b) Long.MAX_VALUE else a + b
    private fun attrs(path: Path) = Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)

    fun scan(cacheDir: File): Snapshot {
        val path = cacheDir.toPath()
        require(!Files.isSymbolicLink(path)) { "Cache directory is a symbolic link" }
        val root = path.toRealPath()
        require(Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) { "Cache directory is unavailable" }
        return Snapshot(root, Category.values().associateWith { category ->
            val base = root.resolve(category.folder)
            val entries = mutableListOf<Entry>()
            var visited = 0
            var skipped = 0
            var incomplete = false
            if (Files.exists(base, LinkOption.NOFOLLOW_LINKS)) {
                if (!Files.isDirectory(base, LinkOption.NOFOLLOW_LINKS)) {
                    skipped++
                } else {
                    fun count(): Boolean {
                        if (++visited <= MAX_ENTRIES) return true
                        incomplete = true
                        return false
                    }
                    try {
                        Files.walkFileTree(base, emptySet<FileVisitOption>(), MAX_DEPTH, object : SimpleFileVisitor<Path>() {
                            override fun preVisitDirectory(dir: Path, attributes: BasicFileAttributes): FileVisitResult =
                                if (!count()) FileVisitResult.TERMINATE
                                else if (attributes.isSymbolicLink || dir.toRealPath() != dir) {
                                    skipped++; FileVisitResult.SKIP_SUBTREE
                                } else FileVisitResult.CONTINUE

                            override fun visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult {
                                if (!count()) return FileVisitResult.TERMINATE
                                if (attributes.isRegularFile && !attributes.isSymbolicLink && file.toRealPath() == file) {
                                    entries += Entry(file, attributes.size(), attributes.lastModifiedTime(), attributes.fileKey())
                                } else {
                                    skipped++
                                    if (attributes.isDirectory) incomplete = true
                                }
                                return FileVisitResult.CONTINUE
                            }

                            override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                                skipped++
                                return if (count()) FileVisitResult.CONTINUE else FileVisitResult.TERMINATE
                            }

                            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                                if (exc != null) skipped++
                                return FileVisitResult.CONTINUE
                            }
                        })
                    } catch (_: IOException) {
                        incomplete = true; skipped++
                    } catch (_: SecurityException) {
                        incomplete = true; skipped++
                    }
                }
            } else if (!Files.notExists(base, LinkOption.NOFOLLOW_LINKS)) {
                incomplete = true; skipped++
            }
            Usage(entries.toList(), skipped, incomplete)
        })
    }

    /**
     * Remove only files in the prior explicit snapshot, not files that appeared afterwards.
     * Retain cache directory structure, all links and non-regular files. Call [requireIdle]
     * before every deletion; the caller owns the launcher-wide activity reservation.
     */
    fun clean(cacheDir: File, snapshot: Snapshot, approved: Set<Category>, requireIdle: () -> Unit): CleanupResult {
        var bytes = 0L
        var files = 0
        var skipped = 0
        try {
            requireIdle()
            if (Files.isSymbolicLink(cacheDir.toPath()) || cacheDir.toPath().toRealPath() != snapshot.root || !Files.isDirectory(snapshot.root, LinkOption.NOFOLLOW_LINKS))
                return CleanupResult(0, 0, 0, true)
            for (category in approved) {
                val base = snapshot.root.resolve(category.folder)
                val usage = snapshot.categories[category] ?: continue
                for (entry in usage.entries) {
                    requireIdle()
                    try {
                        val path = entry.path
                        if (!path.startsWith(base) || path == base || !safePath(snapshot.root, path)) {
                            skipped++; continue
                        }
                        val current = attrs(path)
                        if (!current.isRegularFile || current.isSymbolicLink || current.size() != entry.bytes ||
                            current.lastModifiedTime() != entry.modified || current.fileKey() != entry.key) {
                            skipped++; continue
                        }
                        if (Files.deleteIfExists(path)) {
                            files++; bytes = saturatingAdd(bytes, entry.bytes)
                        } else skipped++
                    } catch (_: IOException) {
                        skipped++
                    } catch (_: SecurityException) {
                        skipped++
                    }
                }
            }
        } catch (_: Exception) {
            return CleanupResult(bytes, files, skipped, true)
        }
        return CleanupResult(bytes, files, skipped, false)
    }

    private fun safePath(root: Path, path: Path): Boolean {
        var parent = path.parent
        while (parent != null && parent != root) {
            if (!Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(parent)) return false
            parent = parent.parent
        }
        if (parent != root || Files.isSymbolicLink(root) || Files.isSymbolicLink(path)) return false
        return path.toRealPath() == path
    }
}
