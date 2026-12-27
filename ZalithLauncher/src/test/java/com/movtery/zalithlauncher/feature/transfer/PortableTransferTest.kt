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
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class PortableTransferTest {
    @get:Rule val temp = TemporaryFolder()

    private fun File.write(path: String, data: String): File = File(this, path).apply {
        parentFile!!.mkdirs(); writeText(data)
    }

    private fun archive(vararg entries: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip -> entries.forEach { (name, data) ->
            zip.putNextEntry(ZipEntry(name)); zip.write(data.toByteArray()); zip.closeEntry()
        } }
    }.toByteArray()

    private val manifest = """{"format":"prism-mobile-instance-v1","name":"demo","worlds":true,"configs":false}"""
    private val versionJson = """{"id":"demo","inheritsFrom":"1.21.1","libraries":[{"name":"org.example:library:1.0","downloads":{"artifact":{"path":"org/example/library/1.0/library.jar"}}}]}"""
    private inline fun fails(block: () -> Unit) {
        try { block(); fail("Expected transfer rejection") } catch (_: IOException) {}
    }
    private fun names(bytes: ByteArray): List<String> = ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        generateSequence { zip.nextEntry?.name }.toList()
    }

    @Test fun roundTripWithOptionalWorldAndControlAndNoSensitiveSettings() {
        val version = temp.newFolder("demo")
        version.write("demo.json", versionJson)
        version.write("demo.jar", "jar")
        version.write("saves/world/level.dat", "world")
        version.write("saves/world/session.lock", "lock")
        version.write("mods/example.jar", "mod")
        version.write("resourcepacks/custom.zip", "resource")
        version.write("shaderpacks/test.zip", "shader")
        version.write("config/mod.conf", "configuration")
        version.write("config/secrets.json", "secret")
        version.write("DotCraft/VersionIcon.png", "icon")
        version.write("DotCraft/VersionConfig.json", "private path")
        version.write("options.txt", "renderDistance:8\nlang:ru_ru\nlastServer:private.example\naccess_token:secret\n")
        version.write("servers.dat", "server data")
        version.write("launcher_accounts.json", "private account")
        val out = ByteArrayOutputStream()
        val fakeControl = """{"layout":"fixture"}""".toByteArray()
        val files = PortableTransfer.export(PortableTransfer.Source("demo", version, version,
            includeWorlds = true, includeConfig = true, graphicsProfile = "balanced", controlLayout = fakeControl), out)
        val paths = names(out.toByteArray())
        assertFalse(paths.any { it.contains("secrets") || it.contains("accounts") || it.contains("session.lock") ||
            it.contains("servers.dat") || it.contains("VersionConfig.json") })
        val target = temp.newFolder("versions")
        val controls = temp.newFolder("controls")
        val existing = controls.write("demo-control.json", "original")
        val imported = PortableTransfer.importCopy(target, ByteArrayInputStream(out.toByteArray())) { name, bytes ->
            assertEquals("demo", name)
            assertArrayEquals(fakeControl, bytes)
            File(controls, "demo-control-2.json").apply { writeBytes(bytes) }
        }
        assertEquals(files, imported.files)
        val dest = imported.directory
        assertEquals("world", File(dest, "saves/world/level.dat").readText())
        assertEquals("jar", File(dest, "demo.jar").readText())
        assertEquals("mod", File(dest, "mods/example.jar").readText())
        assertEquals("resource", File(dest, "resourcepacks/custom.zip").readText())
        assertEquals("shader", File(dest, "shaderpacks/test.zip").readText())
        assertEquals("configuration", File(dest, "config/mod.conf").readText())
        val options = File(dest, "options.txt").readText()
        assertTrue(options.contains("renderDistance:8")); assertTrue(options.contains("lang:ru_ru"))
        assertFalse(options.contains("private.example")); assertFalse(options.contains("secret"))
        val config = File(dest, "DotCraft/VersionConfig.json").readText()
        assertTrue(config.contains("ENABLE")); assertTrue(config.contains("balanced"))
        assertTrue(config.contains("demo-control-2.json")); assertFalse(config.contains("private path"))
        assertFalse(File(dest, "DotCraft/PortableControl.json").exists())
        assertEquals("original", existing.readText())
        fails { PortableTransfer.importCopy(target, ByteArrayInputStream(out.toByteArray())) }
        assertEquals("world", File(dest, "saves/world/level.dat").readText())
    }

    @Test fun availableNameImportRenamesOnlyInstanceFilesAndControlAssignment() {
        val target = temp.newFolder("versions")
        // Case-insensitive collisions are treated as occupied even on case-sensitive storage.
        val original = File(target, "DEMO").apply { mkdir(); write("keep", "untouched") }
        File(target, "demo (2)").mkdir()
        val controls = temp.newFolder("controls")
        val data = archive("prism-transfer.json" to manifest, "instance/demo.json" to versionJson,
            "instance/demo.jar" to "jar", "instance/DotCraft/PortableControl.json" to "layout",
            "prism-transfer.complete" to "3")
        val imported = PortableTransfer.importCopy(target, ByteArrayInputStream(data), nameMode = PortableTransfer.NameMode.AVAILABLE) { name, bytes ->
            assertEquals("demo (3)", name)
            assertEquals("layout", String(bytes))
            controls.write("$name.json", "layout")
        }
        assertEquals("demo (3)", imported.name)
        assertEquals(versionJson, File(imported.directory, "demo (3).json").readText())
        assertEquals("jar", File(imported.directory, "demo (3).jar").readText())
        assertFalse(File(imported.directory, "demo.json").exists())
        assertTrue(File(imported.directory, "DotCraft/VersionConfig.json").readText().contains("demo (3).json"))
        assertEquals("untouched", File(original, "keep").readText())
    }

    @Test fun excludesUnselectedWorldsAndConfigs() {
        val v = temp.newFolder("demo")
        v.write("demo.json", versionJson); v.write("saves/world/level.dat", "save"); v.write("config/mod.cfg","cfg")
        val out = ByteArrayOutputStream()
        PortableTransfer.export(PortableTransfer.Source("demo", v, v, includeWorlds = false), out)
        val entries = names(out.toByteArray())
        assertFalse(entries.any { it.contains("/saves/") || it.contains("/config/") })
        assertTrue(entries.contains("instance/demo.json"))
    }

    @Test fun rejectsTraversalDuplicatesSensitiveEntriesAndMissingCompletionWithoutPublishing() {
        val target = temp.newFolder("versions")
        val cases = listOf(
            archive("prism-transfer.json" to manifest, "instance/../../escape" to "evil"),
            archive("prism-transfer.json" to manifest, "instance/demo.json" to versionJson, "instance/MODS/x.jar" to "x"),
            archive("prism-transfer.json" to manifest, "instance/demo.json" to versionJson, "instance/mods/a.jar" to "a",
                "instance/mods/A.jar" to "b", "prism-transfer.complete" to "3"),
            archive("prism-transfer.json" to manifest, "instance/demo.json" to versionJson, "instance/mods/token.json" to "secret"),
            archive("prism-transfer.json" to manifest, "instance/demo.json" to versionJson),
            archive("prism-transfer.json" to manifest, "instance/demo.json" to versionJson, "prism-transfer.complete" to "99"),
            archive("prism-transfer.json" to manifest, "instance/demo.json" to """{"id":"demo","inheritsFrom":"../elsewhere"}""",
                "prism-transfer.complete" to "1")
        )
        for (case in cases) {
            fails { PortableTransfer.importCopy(target, ByteArrayInputStream(case)) }
            assertTrue(target.listFiles()!!.isEmpty())
        }
        assertFalse(File(target.parentFile, "escape").exists())
    }

    @Test fun linkedPayloadDoesNotReadOutsideInstance() {
        val v = temp.newFolder("demo")
        v.write("demo.json", versionJson)
        val privateFile = temp.newFile("private.txt").apply { writeText("private") }
        val link = File(v, "mods/external.jar").apply { parentFile!!.mkdirs() }
        Files.createSymbolicLink(link.toPath(), privateFile.toPath())
        val out = ByteArrayOutputStream()
        fails { PortableTransfer.export(PortableTransfer.Source("demo", v, v), out) }
        assertFalse(out.toByteArray().toString(Charsets.UTF_8).contains("private"))
    }

    @Test fun portableSettingsRoundTripAndUnknownOrUnsafeValuesRejected() {
        val known = mapOf("gameMenuIcon" to "prism", "prism_monitor_scale_percent" to "70",
            "prism_monitor_position_x" to "900", "prism_monitor_compact" to "true")
        val out = ByteArrayOutputStream()
        PortableSettings.write(out, known)
        assertEquals(known, PortableSettings.read(ByteArrayInputStream(out.toByteArray())))
        fails { PortableSettings.write(ByteArrayOutputStream(), mapOf("currentAccount" to "private")) }
        fails { PortableSettings.write(ByteArrayOutputStream(), mapOf("prism_monitor_scale_percent" to "500")) }
        fails { PortableSettings.read(ByteArrayInputStream("""{"format":"prism-mobile-settings-v1","settings":{"javaArgs":"-Dsecret=x"}}""".toByteArray())) }
        fails { PortableSettings.read(ByteArrayInputStream(ByteArray(70000))) }
    }
}
