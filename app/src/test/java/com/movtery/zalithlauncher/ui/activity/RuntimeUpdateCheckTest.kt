package com.movtery.zalithlauncher.ui.activity

import com.movtery.zalithlauncher.feature.unpack.Jre
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RuntimeUpdateCheckTest {
    @get:Rule val folder = TemporaryFolder()

    private fun createRuntime(name: String, java8: Boolean) {
        val home = File(folder.root, name).apply { mkdirs() }
        File(home, "release").writeText("JAVA_VERSION=test")
        File(home, "pojav_version").writeText("test")
        val jvm = File(home, if (java8) "lib/aarch64/server/libjvm.so" else "lib/server/libjvm.so")
        jvm.parentFile!!.mkdirs()
        jvm.writeText("fake test ELF")
    }

    @Test fun fullApkDoesNotWarnBeforeExtraction() {
        assertEquals(emptyList<Int>(), RuntimeUpdateCheck.missingRuntimes({ it == Jre.JRE_8 || it == Jre.JRE_21 }, folder.root))
    }
    @Test fun lightweightApkRecognizesExistingRuntimesWithoutWrites() {
        createRuntime("Internal-8", true)
        createRuntime("Internal-21", false)
        val before = folder.root.walkTopDown().associate { it.relativeTo(folder.root).path to it.length() }
        assertEquals(emptyList<Int>(), RuntimeUpdateCheck.missingRuntimes({ false }, folder.root))
        assertEquals(before, folder.root.walkTopDown().associate { it.relativeTo(folder.root).path to it.length() })
    }
    @Test fun lightweightApkReportsMissingOrPartialRuntimes() {
        assertEquals(listOf(8,21), RuntimeUpdateCheck.missingRuntimes({ false }, folder.root))
        createRuntime("Internal-8", true)
        createRuntime("Internal-21", false)
        File(folder.root, "Internal-21/pojav_version").delete()
        assertEquals(listOf(21), RuntimeUpdateCheck.missingRuntimes({ false }, folder.root))
    }
}
