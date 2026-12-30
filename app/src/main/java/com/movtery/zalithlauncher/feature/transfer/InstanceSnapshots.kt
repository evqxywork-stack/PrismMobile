package com.movtery.zalithlauncher.feature.transfer

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Local private rollback points, using the validated portable instance format.
 * Restore always creates a NEW isolated instance; original instance/worlds are never altered.
 * The root is deliberately outside instances so a renamed/deleted instance can still be recovered.
 */
object InstanceSnapshots {
    private const val RESERVE_BYTES = 64L * 1024 * 1024
    private val savedName = Regex(".+_[0-9]{8}-[0-9]{6}_[a-f0-9]{8}\\.zip")
    data class Saved(val name: String, val size: Long, val modified: Long)

    private fun directory(root: File, create: Boolean = false): Path {
        val p = root.toPath()
        if (Files.isSymbolicLink(p)) throw IOException("Linked snapshot folder")
        if (create) Files.createDirectories(p)
        if (!Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) throw IOException("Snapshot folder unavailable")
        return p.toRealPath()
    }

    private fun archiveName(sourceName: String): String {
        var name = sourceName.map { if (it.code < 32 || it in "/\\:*?\"<>|") '_' else it }.joinToString("")
            .trim().trim('.').ifBlank { "Instance" }
        while (name.toByteArray(Charsets.UTF_8).size > 120) name = name.dropLast(Character.charCount(name.codePointBefore(name.length)))
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
        return "${name}_${stamp}_${UUID.randomUUID().toString().take(8)}.zip"
    }

    fun list(root: File): List<Saved> {
        if (!Files.exists(root.toPath(), LinkOption.NOFOLLOW_LINKS)) return emptyList()
        val dir = directory(root)
        return Files.newDirectoryStream(dir).use { entries ->
            entries.filter { savedName.matches(it.fileName.toString()) && Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }
                .map { Saved(it.fileName.toString(), Files.size(it), Files.getLastModifiedTime(it, LinkOption.NOFOLLOW_LINKS).toMillis()) }
                .sortedByDescending { it.modified }
        }
    }

    private fun archive(root: File, name: String): Path {
        if (!savedName.matches(name) || name.contains('/') || name.contains('\\')) throw IOException("Invalid snapshot name")
        val dir = directory(root)
        val p = dir.resolve(name)
        if (p.parent != dir || !Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) throw IOException("Snapshot not found")
        return p
    }

    /** Aborted/failed exports never appear among the saved snapshots. */
    fun create(root: File, source: PortableTransfer.Source, ensureIdle: () -> Unit = {}): Saved {
        ensureIdle()
        val dir = directory(root, create = true)
        if (dir.startsWith(source.version.toPath().toRealPath()) || dir.startsWith(source.game.toPath().toRealPath()))
            throw IOException("Snapshot storage must be outside the instance")
        val final = dir.resolve(archiveName(source.name))
        val temp = Files.createTempFile(dir, ".capture-", ".part")
        try {
            var lastCheck = 0L
            fun idleAndSpace() {
                ensureIdle()
                val now = System.nanoTime()
                if (lastCheck == 0L || now - lastCheck > 500_000_000L) {
                    lastCheck = now
                    if (dir.toFile().usableSpace < RESERVE_BYTES) throw IOException("Not enough storage for snapshot")
                }
            }
            idleAndSpace()
            Files.newOutputStream(temp, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING).use { output ->
                PortableTransfer.export(source.copy(includeConfig = true), output, ::idleAndSpace)
            }
            FileChannel.open(temp, StandardOpenOption.WRITE).use { it.force(true) }
            idleAndSpace()
            Files.move(temp, final) // No REPLACE_EXISTING.
            return Saved(final.fileName.toString(), Files.size(final), Files.getLastModifiedTime(final).toMillis())
        } finally { Files.deleteIfExists(temp) }
    }

    fun restoreCopy(root: File, name: String, versions: File, ensureIdle: () -> Unit = {},
                    installControl: ((String, ByteArray) -> File)? = null): PortableTransfer.Imported {
        val input = archive(root, name)
        return Files.newInputStream(input, LinkOption.NOFOLLOW_LINKS).use {
            PortableTransfer.importCopy(versions, it, ensureIdle, PortableTransfer.NameMode.SNAPSHOT_COPY, installControl)
        }
    }

    /** Explicitly invoked only when the user has selected an Android document destination. */
    fun export(root: File, name: String, destination: OutputStream) {
        val input = archive(root, name)
        Files.newInputStream(input, LinkOption.NOFOLLOW_LINKS).use { it.copyTo(destination) }
    }

    /** Only the selected archive, never another directory or file. */
    fun delete(root: File, name: String) { Files.delete(archive(root, name)) }
}
