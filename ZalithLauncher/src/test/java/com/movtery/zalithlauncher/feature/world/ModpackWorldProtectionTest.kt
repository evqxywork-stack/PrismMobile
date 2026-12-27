package com.movtery.zalithlauncher.feature.world

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.util.zip.ZipFile

class ModpackWorldProtectionTest {
    @Rule @JvmField val folder = TemporaryFolder()

    private fun world(game: File, name: String) = File(game, "saves/$name").apply {
        File(this, "region").mkdirs()
        File(this, "level.dat").writeText(name)
        File(this, "region/r.0.0.mca").writeText("chunks-$name")
        File(this, "session.lock").writeText("lock")
    }

    @Test fun backsUpEveryWorldAsIndependentVerifiedArchive() {
        val game = folder.newFolder("game")
        val worlds = listOf(world(game, "Old world"), world(game, "Другой мир"))
        val backupDir = folder.newFolder("backups")
        File(game,"saves/notes").writeText("not a world")
        assertEquals(2, ModpackWorldProtection.backupAll(game, backupDir).size)
        val archives = WorldArchives.listBackups(backupDir)
        val names = archives.map { archive ->
            ZipFile(archive).use { zip ->
                assertNull(zip.getEntry("session.lock"))
                val name = zip.getInputStream(zip.getEntry("level.dat")).bufferedReader().use { it.readText() }
                assertEquals("chunks-$name", zip.getInputStream(zip.getEntry("region/r.0.0.mca")).bufferedReader().use { it.readText() })
                name
            }
        }
        assertEquals(worlds.map { it.name }.toSet(), names.toSet())
        worlds.forEach { assertEquals(it.name, File(it,"level.dat").readText()); assertTrue(File(it, "session.lock").isFile) }
    }

    @Test fun failurePreventsContinuationAndKeepsVerifiedEarlierBackups() {
        val game = folder.newFolder("game")
        val a = world(game, "A")
        val b = world(game, "B")
        val backupDir = folder.newFolder("backups")
        FileChannel.open(File(b, "session.lock").toPath(), StandardOpenOption.WRITE).use { channel ->
            channel.lock().use {
                assertThrows(IOException::class.java) {
                    ModpackWorldProtection.backupAll(game, backupDir)
                }
            }
        }
        assertEquals(1, WorldArchives.listBackups(backupDir).size)
        assertFalse(backupDir.list()!!.any { it.endsWith(".part") })
        assertEquals("A", File(a,"level.dat").readText())
        assertEquals("B", File(b,"level.dat").readText())
    }

    @Test fun emptySavesIsDifferentFromUnreadableOrMissingSource() {
        val game = folder.newFolder("game")
        assertTrue(ModpackWorldProtection.listWorldNames(game).isEmpty())
        assertThrows(IOException::class.java) {
            ModpackWorldProtection.listWorldNames(File(game, "missing"))
        }
        File(game, "saves").writeText("not a directory")
        assertThrows(IOException::class.java) { ModpackWorldProtection.listWorldNames(game) }
    }

    @Test fun refusesExistingIncompleteInstanceAndDanglingDestinationSymlink() {
        val dir = folder.newFolder("versions")
        val target = File(dir, "fresh")
        ModpackWorldProtection.requireFreshDestination(target)
        assertTrue(target.mkdir())
        assertThrows(IOException::class.java) { ModpackWorldProtection.requireFreshDestination(target) }
        val link = File(dir, "link")
        Files.createSymbolicLink(link.toPath(), File(dir,"missing").toPath())
        assertThrows(IOException::class.java) { ModpackWorldProtection.requireFreshDestination(link) }
    }
    @Test fun rejectsModpackArchiveAndDownloadPathsThatEscapeFreshInstance() {
        for (path in listOf("../Other instance/saves/a", "/absolute", "mods/../../escape", "C:/bad", "mods\\escape")) {
            assertThrows(IOException::class.java) { ModpackWorldProtection.requireSafeRelativePath(path) }
        }
        ModpackWorldProtection.requireSafeRelativePath("mods/runtime.jar")
        ModpackWorldProtection.requireSafeRelativePath("overrides/config/")
        val pack = folder.newFile("hostile.zip")
        java.util.zip.ZipOutputStream(pack.outputStream()).use {
            it.putNextEntry(java.util.zip.ZipEntry("overrides/../../Old pack/saves/level.dat"))
            it.write(byteArrayOf(1))
            it.closeEntry()
        }
        ZipFile(pack).use { zip ->
            assertThrows(IOException::class.java) { ModpackWorldProtection.validateArchive(zip) }
        }
    }
}
