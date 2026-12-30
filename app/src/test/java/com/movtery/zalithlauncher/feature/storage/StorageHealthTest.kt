package com.movtery.zalithlauncher.feature.storage

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files

class StorageHealthTest {
    @Rule @JvmField val folder = TemporaryFolder()

    private fun create(root: File, path: String, data: String = "cached"): File =
        File(root, path).apply { parentFile!!.mkdirs(); writeText(data) }

    @Test fun onlyWhitelistedMeasuredFilesAreDeletedAndOtherDataPreserved() {
        val root = folder.newFolder("cache")
        val cache = create(root, "string_cache/fabric.json", "012345")
        val otherCache = create(root, "addons_info_cache/Foo", "xyz")
        val native = create(root, "natives/26.4/libfoo.so", "abcd")
        val lwjgl = create(root, "lwjgl-extract/3.4/foo", "tmp")
        val protected = listOf("saves/world/level.dat", "mods/sodium.jar", "backup/one.zip", "runtimes/java25",
            "accounts/accounts.json", "keys/curseforge", "download/cache.jar", "unknown", "string_cache_other/one")
            .map { create(root, it) }
        val snapshot = StorageHealth.scan(root)
        assertEquals(6L, snapshot.categories.getValue(StorageHealth.Category.LOADER_METADATA).bytes)
        assertEquals(3L, snapshot.categories.getValue(StorageHealth.Category.ADDON_METADATA).bytes)
        assertEquals(4L, snapshot.categories.getValue(StorageHealth.Category.EXTRACTED_NATIVE_LIBRARIES).bytes)
        assertEquals(3L, snapshot.categories.getValue(StorageHealth.Category.LWJGL_TEMP).bytes)
        val newFile = create(root, "string_cache/new.json")
        val result = StorageHealth.clean(root, snapshot, setOf(StorageHealth.Category.LOADER_METADATA)) {}
        assertEquals(1, result.files)
        assertEquals(6L, result.bytes)
        assertFalse(cache.exists())
        assertTrue(listOf(otherCache, native, lwjgl, newFile).all { it.isFile })
        assertTrue(protected.all { it.readText() == "cached" })
    }

    @Test fun linksAreNeverTraversedAndOutsideContentIsPreserved() {
        val cache = folder.newFolder("cache")
        val outside = folder.newFolder("world")
        val real = create(outside, "level.dat", "private world")
        val category = File(cache,"string_cache").apply { mkdir() }
        val safe = create(category, "valid.json")
        val directoryLink = File(category,"world-link").toPath()
        val fileLink = File(category,"world-file").toPath()
        val categoryLink = File(cache,"addons_info_cache").toPath()
        Files.createSymbolicLink(directoryLink, outside.toPath())
        Files.createSymbolicLink(fileLink, real.toPath())
        Files.createSymbolicLink(categoryLink, outside.toPath())
        val snapshot = StorageHealth.scan(cache)
        val data = snapshot.categories.getValue(StorageHealth.Category.LOADER_METADATA)
        assertEquals(1, data.files)
        assertEquals(2, data.skipped)
        assertEquals(0, snapshot.categories.getValue(StorageHealth.Category.ADDON_METADATA).files)
        val result = StorageHealth.clean(cache, snapshot, StorageHealth.Category.values().toSet()) {}
        assertEquals(1, result.files)
        assertFalse(safe.exists())
        assertTrue(Files.isSymbolicLink(directoryLink))
        assertTrue(Files.isSymbolicLink(fileLink))
        assertTrue(Files.isSymbolicLink(categoryLink))
        assertEquals("private world", real.readText())
    }

    @Test fun changedFilesAndSwappedDirectoriesAreNotRemoved() {
        val cache = folder.newFolder("cache")
        val file = create(cache,"string_cache/changed.json")
        val native = create(cache,"natives/v1/library")
        val snapshot = StorageHealth.scan(cache)
        file.writeText("some new content")
        val moved = folder.newFolder("renamed").let { File(it, "v1") }
        assertTrue(native.parentFile!!.renameTo(moved))
        Files.createSymbolicLink(File(cache,"natives/v1").toPath(), moved.toPath())
        val result = StorageHealth.clean(cache,snapshot,StorageHealth.Category.values().toSet()) {}
        assertEquals(0,result.files)
        assertEquals(2,result.skipped)
        assertEquals("some new content",file.readText())
        assertTrue(File(moved,"library").exists())
    }

    @Test fun symbolicCacheRootIsRejected() {
        val real = folder.newFolder("actual-cache")
        val item = create(real, "string_cache/item")
        val snapshot = StorageHealth.scan(real)
        val alias = File(folder.root,"alias")
        Files.createSymbolicLink(alias.toPath(), real.toPath())
        assertThrows(IllegalArgumentException::class.java) { StorageHealth.scan(alias) }
        val stopped = StorageHealth.clean(alias,snapshot,StorageHealth.Category.values().toSet()) {}
        assertTrue(stopped.stopped)
        assertTrue(item.exists())
    }

    @Test fun idleGuardPreventsAndInterruptsDeletion() {
        val cache = folder.newFolder("cache")
        val files = (1..5).map { create(cache,"string_cache/$it") }
        val snapshot = StorageHealth.scan(cache)
        val selection = setOf(StorageHealth.Category.LOADER_METADATA)
        val blocked = StorageHealth.clean(cache,snapshot,selection) { throw IOException("game active") }
        assertTrue(blocked.stopped)
        assertEquals(0,blocked.files)
        assertTrue(files.all { it.exists() })
        var checks = 0
        val stopped = StorageHealth.clean(cache,snapshot,selection) {
            if (++checks > 2) throw IOException("new task")
        }
        assertTrue(stopped.stopped)
        assertEquals(1,stopped.files)
        assertEquals(4,files.count { it.exists() })
    }
}
