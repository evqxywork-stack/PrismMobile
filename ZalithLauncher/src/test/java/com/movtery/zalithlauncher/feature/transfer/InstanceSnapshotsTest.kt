package com.movtery.zalithlauncher.feature.transfer

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files

class InstanceSnapshotsTest {
    @get:Rule val temp = TemporaryFolder()
    private fun File.put(path: String, data: String) = File(this, path).apply { parentFile!!.mkdirs(); writeText(data) }
    private val versionJson = """{"id":"demo","inheritsFrom":"1.21.1"}"""
    private inline fun rejects(action: () -> Unit) {
        try { action(); fail("Expected IOException") } catch (_: IOException) {}
    }
    private fun instance(versions: File) = File(versions, "demo").apply {
        mkdirs(); put("demo.json", versionJson); put("demo.jar", "original jar")
        put("mods/old.jar", "old mod"); put("mods/disabled.jar.disabled", "old disabled")
        put("config/mod.toml", "old config"); put("kubejs/server_scripts/test.js", "old script")
        put("config/token.json", "private token")
        put("saves/world/level.dat", "world")
    }

    @Test fun rollbackRecreatesOldModsAndConfigsWithoutMutatingNewWorldOrSource() {
        val versions = temp.newFolder("versions")
        val instance = instance(versions)
        val backups = temp.newFolder("snapshots")
        val saved = InstanceSnapshots.create(backups, PortableTransfer.Source("demo", instance, instance, includeWorlds = false))
        assertEquals(saved.name, InstanceSnapshots.list(backups).single().name)
        assertTrue(saved.size > 0)
        instance.put("mods/old.jar", "new mod")
        instance.put("mods/new.jar", "added mod")
        instance.put("config/mod.toml", "new config")
        instance.put("saves/world/level.dat", "updated world")
        val restored = InstanceSnapshots.restoreCopy(backups, saved.name, versions)
        assertEquals("demo - snapshot", restored.name)
        val copy = restored.directory
        assertEquals(versionJson, File(copy, "demo - snapshot.json").readText())
        assertEquals("original jar", File(copy, "demo - snapshot.jar").readText())
        assertEquals("old mod", File(copy, "mods/old.jar").readText())
        assertEquals("old disabled", File(copy, "mods/disabled.jar.disabled").readText())
        assertEquals("old config", File(copy, "config/mod.toml").readText())
        assertEquals("old script", File(copy, "kubejs/server_scripts/test.js").readText())
        assertFalse(File(copy, "config/token.json").exists())
        assertFalse(File(copy, "mods/new.jar").exists())
        assertFalse(File(copy, "saves").exists())
        assertTrue(File(copy, "DotCraft/VersionConfig.json").readText().contains("ENABLE"))
        assertEquals("new mod", File(instance, "mods/old.jar").readText())
        assertEquals("new config", File(instance, "config/mod.toml").readText())
        assertEquals("updated world", File(instance, "saves/world/level.dat").readText())
        assertEquals("demo - snapshot (2)", InstanceSnapshots.restoreCopy(backups, saved.name, versions).name)
    }

    @Test fun exportIsPortableAndCloudImportWithSameNameUsesSeparateCopy() {
        val versions = temp.newFolder("versions")
        val instance = instance(versions)
        val backups = temp.newFolder("snapshots")
        val saved = InstanceSnapshots.create(backups, PortableTransfer.Source("demo", instance, instance,
            includeWorlds = true))
        val bytes = ByteArrayOutputStream().also { InstanceSnapshots.export(backups, saved.name, it) }.toByteArray()
        assertEquals(saved.size, bytes.size.toLong())
        val imported = PortableTransfer.importCopy(versions, ByteArrayInputStream(bytes), nameMode = PortableTransfer.NameMode.AVAILABLE)
        assertEquals("demo (2)", imported.name)
        assertEquals("world", File(imported.directory, "saves/world/level.dat").readText())
        assertEquals(versionJson, File(imported.directory, "demo (2).json").readText())
        assertEquals("original jar", File(imported.directory, "demo (2).jar").readText())
        assertTrue(File(instance, "demo.json").exists())
        assertEquals("world", File(instance, "saves/world/level.dat").readText())
        // Deleting a snapshot cannot delete the restored game or exported archive bytes.
        InstanceSnapshots.delete(backups, saved.name)
        assertTrue(InstanceSnapshots.list(backups).isEmpty())
        assertTrue(File(imported.directory, "saves/world/level.dat").exists())
        val otherDevice = temp.newFolder("remote-versions")
        assertEquals("demo", PortableTransfer.importCopy(otherDevice, ByteArrayInputStream(bytes)).name)
    }

    @Test fun incompleteOrLinkedSnapshotsDoNotPublishAndDeleteRejectsOutsideRoot() {
        val versions = temp.newFolder("versions")
        val instance = instance(versions)
        val root = temp.newFolder("snapshots")
        var calls = 0
        rejects { InstanceSnapshots.create(root, PortableTransfer.Source("demo", instance, instance)) {
            if (++calls > 4) throw IOException("Stopped")
        } }
        assertTrue(root.listFiles()!!.isEmpty())
        val outside = temp.newFile("outside.txt").apply { writeText("untouched") }
        rejects { InstanceSnapshots.delete(root, "../outside.txt") }
        val link = File(root, "demo_20261224-120000_aabbccdd.zip")
        Files.createSymbolicLink(link.toPath(), outside.toPath())
        assertTrue(InstanceSnapshots.list(root).isEmpty())
        rejects { InstanceSnapshots.export(root, link.name, ByteArrayOutputStream()) }
        rejects { InstanceSnapshots.delete(root, link.name) }
        assertEquals("untouched", outside.readText())
    }
}
