package com.movtery.zalithlauncher.launch

import com.google.gson.Gson
import net.kdt.pojavlaunch.JMinecraftVersionList
import org.junit.Assert.*
import org.junit.Test

class RuntimeCompatibilityTest {
    private val candidates = listOf(8, 17, 21, 25).map { RuntimeCompatibility.Candidate("Internal-$it", it) }
    private fun major(json: String): Int {
        val version = Gson().fromJson(json, JMinecraftVersionList.Version::class.java)
        return RuntimeCompatibility.requiredMajor(version.javaVersion?.majorVersion, version.id)
    }

    @Test fun officialVersionMilestones() {
        // Fields from official Mojang version_manifest_v2 and per-version manifests.
        // 26.4.1 metadata: piston-meta.mojang.com/v1/packages/2e78ccd27d8b41f8450ba452a9d47689ee544578/26.4.1.json
        val rows = listOf("1.7.2" to 8, "b1.7.3" to 8, "1.16.5" to 8, "1.17.1" to 16,
            "1.18" to 17, "1.20.4" to 17, "1.20.5" to 21, "1.21.11" to 21,
            "26.1-snapshot-1" to 25, "26.1" to 25, "26.4.1" to 25)
        for ((id, required) in rows) {
            assertEquals(required, major("""{"id":"$id","javaVersion":{"majorVersion":$required}}"""))
            val selected = RuntimeCompatibility.chooseAutomatic(required, candidates, "Internal-25")
            assertEquals(if (required == 16) 17 else required, selected?.major)
        }
    }

    @Test fun automaticNeverSilentlyUsesTooOldOrTooNewJava() {
        assertNull(RuntimeCompatibility.chooseAutomatic(25, candidates.filterNot { it.major == 25 }, "Internal-21"))
        assertNull(RuntimeCompatibility.chooseAutomatic(8, candidates.filterNot { it.major == 8 }, "Internal-21"))
        assertFalse(RuntimeCompatibility.acceptsExplicit(25, 21))
        assertTrue(RuntimeCompatibility.acceptsExplicit(21, 25))
        assertEquals(17, RuntimeCompatibility.installationMajor(16))
        assertEquals(8, RuntimeCompatibility.requiredMajor(null,"a1.2.6"))
        assertEquals(25,RuntimeCompatibility.requiredMajor(null,"26.4.1"))
        assertEquals(21,RuntimeCompatibility.requiredMajor(null,"1.20.5"))
        assertEquals(17,RuntimeCompatibility.requiredMajor(null,"1.20.4"))
        assertEquals(8,RuntimeCompatibility.requiredMajor(null,"21w18a"))
        assertEquals(16,RuntimeCompatibility.requiredMajor(null,"21w19a"))
        assertEquals(16,RuntimeCompatibility.requiredMajor(null,"1.18-pre1"))
        assertEquals(17,RuntimeCompatibility.requiredMajor(null,"1.18-pre2"))
        assertEquals(17,RuntimeCompatibility.requiredMajor(null,"24w13a"))
        assertEquals(21,RuntimeCompatibility.requiredMajor(null,"24w14a"))
        assertEquals(0,RuntimeCompatibility.requiredMajor(null,"unknown-import"))
    }

    @Test fun detectsVerifiedLibraryTransitionsWithoutGuessingFromVersionLabels() {
        // Verified official 26.1, 26.2, 26.4.1 library coordinate excerpts.
        assertEquals(RuntimeCompatibility.NativeBackend.LEGACY_GLFW,
            RuntimeCompatibility.nativeBackend(listOf("org.lwjgl:lwjgl-glfw:3.4.1")))
        assertEquals(RuntimeCompatibility.NativeBackend.MODERN_LWJGL,
            RuntimeCompatibility.nativeBackend(listOf("org.lwjgl:lwjgl-glfw:3.4.1", "org.lwjgl:lwjgl-spvc:3.4.1")))
        assertEquals(RuntimeCompatibility.NativeBackend.SDL3,
            RuntimeCompatibility.nativeBackend(listOf("org.lwjgl:lwjgl-sdl:3.4.3-mojang", "org.lwjgl:lwjgl-spvc:3.4.3-mojang")))
    }
}
