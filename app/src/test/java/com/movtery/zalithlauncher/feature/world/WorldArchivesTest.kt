package com.movtery.zalithlauncher.feature.world

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class WorldArchivesTest {
    @Rule @JvmField val folder = TemporaryFolder()

    private fun world(game: File): File = File(game, "saves/My World").apply {
        File(this, "region").mkdirs()
        File(this, "empty-folder").mkdirs()
        File(this, "level.dat").writeBytes(byteArrayOf(1, 2, 3, 4))
        File(this, "region/r.0.0.mca").writeBytes(ByteArray(160000) { (it % 253).toByte() })
        File(this, "session.lock").writeText("old lock")
    }

    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { out ->
            entries.forEach { (name, value) ->
                out.putNextEntry(ZipEntry(name)); out.write(value.toByteArray()); out.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    @Test fun backupRoundTripNeverOverwritesExistingWorld() {
        val game = folder.newFolder("game")
        val original = world(game)
        val backups = folder.newFolder("backup")
        val archive = WorldArchives.createBackup(game, original.name, backups)
        assertTrue(archive.isFile)
        assertEquals(listOf(archive), WorldArchives.listBackups(backups))
        assertEquals(listOf(original), WorldArchives.listWorlds(game))
        val names = mutableListOf<String>()
        ZipInputStream(archive.inputStream()).use {
            while (true) { val entry = it.nextEntry ?: break; names += entry.name; it.closeEntry() }
        }
        assertTrue(names.contains("level.dat"))
        assertTrue(names.contains("region/r.0.0.mca"))
        assertFalse(names.contains("session.lock"))
        val restored = archive.inputStream().use { WorldArchives.restoreCopy(game, it, original.name) }
        assertNotEquals(original, restored)
        assertArrayEquals(File(original, "level.dat").readBytes(), File(restored, "level.dat").readBytes())
        assertArrayEquals(File(original, "region/r.0.0.mca").readBytes(), File(restored, "region/r.0.0.mca").readBytes())
        assertTrue(File(restored, "empty-folder").isDirectory)
        assertFalse(File(restored, "session.lock").exists())
        assertTrue(File(original, "session.lock").exists())
    }

    @Test fun rejectsTraversalAndAbsolutePathsWithoutLeavingPartialWorld() {
        val game = folder.newFolder("game")
        val original = world(game)
        for (bad in listOf("../escape", "/absolute", "a/../escape", "C:/escape", "a\\escape", "a//b", "./level.dat")) {
            val archive = zip("level.dat" to "world", bad to "NO")
            assertThrows(IOException::class.java) {
                WorldArchives.restoreCopy(game, ByteArrayInputStream(archive), "Dangerous")
            }
            assertEquals(listOf(original.name), File(game, "saves").list()!!.sorted())
        }
        assertFalse(File(game, "escape").exists())
    }

    @Test fun acceptsSingleWrappedWorldButRejectsUnrelatedFiles() {
        val game = folder.newFolder("game")
        val good = zip("World/level.dat" to "data", "World/region/test.mca" to "chunk")
        val result = WorldArchives.restoreCopy(game, ByteArrayInputStream(good), "Imported")
        assertEquals("data", File(result, "level.dat").readText())
        val bad = zip("World/level.dat" to "one", "Extra/content.txt" to "two")
        assertThrows(IOException::class.java) { WorldArchives.restoreCopy(game, ByteArrayInputStream(bad), "Unrelated") }
        assertFalse(File(game, "saves/Unrelated").exists())
        assertFalse(File(game, "saves").list()!!.any { it.startsWith(".prism-restore-") })
    }

    @Test fun symlinkIsNotFollowedByBackupOrStorageScan() {
        val game = folder.newFolder("game")
        val original = world(game)
        val backups = folder.newFolder("backups")
        val outside = folder.newFile("outside").apply { writeBytes(ByteArray(1024)) }
        Files.createSymbolicLink(File(original, "escape").toPath(), outside.toPath())
        val usage = WorldArchives.usage(original)
        assertEquals(4L + 160000 + "old lock".length, usage.bytes)
        assertEquals(1L, usage.skipped)
        assertThrows(IOException::class.java) { WorldArchives.createBackup(game, original.name, backups) }
        assertTrue(backups.list()!!.isEmpty())
    }

    @Test fun liveWorldLockPreventsBackupAndCleansTemporaryArchive() {
        val game = folder.newFolder("game")
        val original = world(game)
        val backups = folder.newFolder("backups")
        FileChannel.open(File(original, "session.lock").toPath(), StandardOpenOption.WRITE).use { channel ->
            channel.lock().use {
                assertThrows(IOException::class.java) { WorldArchives.createBackup(game, original.name, backups) }
            }
        }
        assertTrue(backups.list()!!.isEmpty())
    }

    @Test fun cancellationDuringRestoreLeavesOriginalIntact() {
        val game = folder.newFolder("game")
        val original = world(game)
        val archive = zip("level.dat" to "test", "region/r.mca" to "abc")
        var checks = 0
        assertThrows(IOException::class.java) {
            WorldArchives.restoreCopy(game, ByteArrayInputStream(archive), "Cancelled") {
                if (++checks > 3) throw IOException("game started")
            }
        }
        assertEquals(listOf(original.name), File(game, "saves").list()!!.sorted())
    }
}
