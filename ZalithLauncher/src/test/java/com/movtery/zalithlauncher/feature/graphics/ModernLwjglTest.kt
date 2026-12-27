package com.movtery.zalithlauncher.feature.graphics

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class ModernLwjglTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun officialVersionRouting() {
        assertNull(ModernLwjgl.selectLibraries(listOf("org.lwjgl:lwjgl:3.3.3")))
        assertNull(ModernLwjgl.selectLibraries(listOf("org.lwjgl.lwjgl:lwjgl:2.9.4-nightly")))
        assertEquals(ModernLwjgl.Selection("3.4.1",false,false),ModernLwjgl.selectLibraries(
            listOf("org.lwjgl:lwjgl:3.4.1","org.lwjgl:lwjgl-glfw:3.4.1")))
        assertEquals(ModernLwjgl.Selection("3.4.1",false,true),ModernLwjgl.selectLibraries(
            listOf("org.lwjgl:lwjgl:3.4.1:unsafe","org.lwjgl:lwjgl-spvc:3.4.1")))
        assertEquals(ModernLwjgl.Selection("3.4.3",true,true),ModernLwjgl.selectLibraries(
            listOf("org.lwjgl:lwjgl:3.4.3-mojang","org.lwjgl:lwjgl-sdl:3.4.3-mojang")))
    }

    @Test fun shippedManifestsHaveCoherentNativeAndJavaComponents() {
        for (version in listOf("3.4.1", "3.4.3")) {
            val relative = "src/main/assets/components/lwjgl-modern/$version/manifest.json"
            val file = listOf(File(relative), File("ZalithLauncher/$relative")).first { it.isFile }
            val manifest = ModernLwjgl.parseManifest(file.readText(), version)
            val paths = manifest.files.orEmpty().map { it.path } +
                manifest.archives.orEmpty().flatMap { archive -> archive.files.orEmpty().map { it.path } }
            assertTrue(paths.contains("natives/arm64-v8a/libopenal.so"))
            assertTrue(paths.contains("natives/arm64-v8a/libshaderc.so"))
            assertTrue(paths.contains("natives/arm64-v8a/liblwjgl.so"))
        }
    }

    @Test fun onlyVersionLocalJarAndNativeTargetsAccepted() {
        assertTrue(ModernLwjgl.isTargetPath("lwjgl-sdl.jar"))
        assertTrue(ModernLwjgl.isTargetPath("natives/arm64-v8a/liblwjgl.so"))
        for (bad in listOf("../lwjgl.jar","/lwjgl.jar","natives/arm64-v8a/../../liblwjgl.so",
            "natives/x86/liblwjgl.so","nested/lwjgl.jar","liblwjgl.so","natives/arm64-v8a/libx\\y.so")) {
            assertFalse(bad,ModernLwjgl.isTargetPath(bad))
        }
    }

    @Test fun verifiedCopyRejectsHashAndSizeMismatch() {
        val content = "engine".toByteArray()
        val sha = MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it.toInt() and 255) }
        val good = File(folder.root,"good")
        ModernLwjgl.copyVerified(ByteArrayInputStream(content),good,content.size.toLong(),sha)
        assertArrayEquals(content,good.readBytes())
        for ((size,hash) in listOf(content.size.toLong()-1 to sha,content.size.toLong()+1 to sha,
            content.size.toLong() to "0".repeat(64))) {
            val bad = File(folder.root,"bad")
            try {
                ModernLwjgl.copyVerified(ByteArrayInputStream(content),bad,size,hash)
                fail("Expected integrity rejection")
            } catch (expected:IOException) {
                assertFalse(bad.exists())
            }
        }
    }
}
