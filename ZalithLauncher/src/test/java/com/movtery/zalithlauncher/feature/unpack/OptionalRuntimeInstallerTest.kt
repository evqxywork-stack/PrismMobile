package com.movtery.zalithlauncher.feature.unpack

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OptionalRuntimeInstallerTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun java16MapsToCompatible17AndNewReleasesUse25() {
        assertEquals(17, OptionalRuntimeInstaller.downloadableMajor(16))
        assertEquals(17, OptionalRuntimeInstaller.downloadableMajor(17))
        assertEquals(25, OptionalRuntimeInstaller.downloadableMajor(25))
        assertEquals(0, OptionalRuntimeInstaller.downloadableMajor(26))
        assertEquals(21_711_080L, OptionalRuntimeInstaller.downloadSize(17))
        assertEquals(38_238_196L, OptionalRuntimeInstaller.downloadSize(25))
    }

    @Test fun rejectsTruncatedAndTamperedArchives() {
        val file = folder.newFile()
        val artifact = OptionalRuntimeInstaller.Artifact("fixture", 3, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        file.writeText("abc")
        assertTrue(OptionalRuntimeInstaller.verify(file, artifact))
        file.writeText("abd")
        assertFalse(OptionalRuntimeInstaller.verify(file, artifact))
        file.writeText("ab")
        assertFalse(OptionalRuntimeInstaller.verify(file, artifact))
    }
}
