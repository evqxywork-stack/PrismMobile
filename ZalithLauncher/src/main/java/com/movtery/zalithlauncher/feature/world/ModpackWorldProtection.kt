package com.movtery.zalithlauncher.feature.world

import android.content.Context
import com.movtery.zalithlauncher.feature.version.VersionsManager
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption

/**
 * A modpack update is installed as a NEW instance. Existing instances are never
 * merged, deleted or overwritten. If a source is selected, back up its worlds
 * before invoking either actual modpack installer.
 */
object ModpackWorldProtection {
    data class Plan(val name: String, val destination: File, val source: File?, val backup: Boolean)

    fun requireFreshDestination(destination: File) {
        val path = destination.toPath()
        if (!Files.notExists(path, LinkOption.NOFOLLOW_LINKS))
            throw IOException("The destination instance folder already exists or is inaccessible.")
    }

    /** Reject manifests/archive paths that could write outside the new instance. */
    fun requireSafeRelativePath(path: String) {
        WorldArchives.archivePath(path)
    }

    /** Validate every ZIP entry before any extraction or download. */
    fun validateArchive(zip: java.util.zip.ZipFile) {
        val entries = zip.entries()
        while (entries.hasMoreElements()) requireSafeRelativePath(entries.nextElement().name)
    }

    /** Do not mistake storage/permission errors for an empty list of worlds. */
    fun listWorldNames(gameDir: File): List<String> {
        val game = gameDir.toPath()
        if (!Files.isDirectory(game, LinkOption.NOFOLLOW_LINKS))
            throw IOException("Source game folder is missing or inaccessible.")
        val saves = game.resolve("saves")
        if (Files.notExists(saves, LinkOption.NOFOLLOW_LINKS)) return emptyList()
        if (!Files.isDirectory(saves, LinkOption.NOFOLLOW_LINKS))
            throw IOException("Source saves folder is inaccessible or not a directory.")
        return Files.newDirectoryStream(saves).use { entries ->
            entries.mapNotNull { path ->
                val name = path.fileName.toString()
                if (name.startsWith(".prism-restore-")) return@mapNotNull null
                if (Files.isSymbolicLink(path)) throw IOException("Unsafe symbolic link in saves.")
                if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                    if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                        throw IOException("Could not inspect a source save.")
                    return@mapNotNull null
                }
                val level = path.resolve("level.dat")
                if (Files.isRegularFile(level, LinkOption.NOFOLLOW_LINKS)) name
                else if (Files.notExists(level, LinkOption.NOFOLLOW_LINKS)) null
                else throw IOException("Could not inspect a source world.")
            }.sorted()
        }
    }

    /**
     * All eligible worlds must be archived and verified before continuation.
     * Each verified archive is retained even if a later archive fails. This
     * does not delete any earlier backup, mutate worlds, or publish .part files.
     */
    fun backupAll(gameDir: File, backupDir: File, ensureIdle: () -> Unit = {}): List<File> {
        ensureIdle()
        return listWorldNames(gameDir).map { name ->
            WorldArchives.createBackup(gameDir, name, backupDir, ensureIdle)
        }.also { ensureIdle() }
    }

    @JvmStatic
    @Throws(IOException::class)
    fun prepare(context: Context, plan: Plan): List<File> {
        val destination = VersionsManager.getVersionPath(plan.name)
        if (destination.absoluteFile != plan.destination.absoluteFile)
            throw IOException("The active instance root changed. Select the destination again.")
        requireFreshDestination(destination)
        if (!plan.backup) return emptyList()
        val source = plan.source ?: throw IOException("Choose a source instance first.")
        val uiRussian = context.resources.configuration.locales[0].language == "ru"
        return try {
            // Game launch is also blocked by the install progress task. Avoid
            // thousands of Binder calls per large region file, while still
            // checking at the beginning, periodically, and at the end.
            var lastCheck = Long.MIN_VALUE
            fun check(force: Boolean) {
                val now = android.os.SystemClock.elapsedRealtime()
                if (force || lastCheck == Long.MIN_VALUE || now - lastCheck >= 250L) {
                    WorldArchives.requireGameStopped(context)
                    lastCheck = now
                }
                if (Thread.currentThread().isInterrupted) throw IOException("Backup cancelled")
            }
            check(true)
            val backups = backupAll(source, WorldArchives.backupDirectory(context, source)) { check(false) }
            check(true)
            requireFreshDestination(destination)
            backups
        } catch (e: Exception) {
            throw IOException(
                if (uiRussian) "Установка отменена: не удалось создать резервные копии всех миров. Исходная сборка не изменена."
                else "Installation cancelled: could not back up every world. The source instance is unchanged.", e
            )
        }
    }
}
