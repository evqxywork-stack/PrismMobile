package com.movtery.zalithlauncher.feature.diagnostics

import com.movtery.zalithlauncher.feature.diagnostics.PrismRecovery.Kind
import com.movtery.zalithlauncher.feature.diagnostics.PrismRecovery.Status
import java.nio.file.Files
import java.nio.file.Path
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PrismRecoveryTest {
    @get:Rule val folder=TemporaryFolder()
    private val payload="official bytes".toByteArray()
    private fun root():Path=folder.root.toPath().toRealPath()
    private fun ref(path:String="libraries/com/test/artifact.jar",kind:Kind=Kind.LIBRARY)=
        requireNotNull(PrismRecovery.reference(path,"https://libraries.minecraft.net/test.jar",
            PrismRecovery.hash(payload),payload.size.toLong(),kind))

    @Test fun missingDamagedAndGoodFilesAreReallyDistinguished() {
        val root=root();val r=ref();val target=root.resolve(r.relative)
        assertEquals(Status.MISSING,PrismRecovery.inspect(root,r))
        Files.createDirectories(target.parent);Files.write(target,ByteArray(payload.size))
        assertEquals(Status.DAMAGED,PrismRecovery.inspect(root,r))
        Files.write(target,payload)
        assertEquals(Status.OK,PrismRecovery.inspect(root,r))
    }
    @Test fun repairChecksBytesAndNeverReplacesWithCorruptDownload() {
        val root=root();val r=ref();val target=root.resolve(r.relative)
        Files.createDirectories(target.parent)
        val old=byteArrayOf(1,2,3);Files.write(target,old)
        val worlds=root.resolve("versions/existing/saves/world/level.dat");Files.createDirectories(worlds.parent);Files.write(worlds,old)
        val mods=root.resolve("versions/existing/mods/my-mod.jar");Files.createDirectories(mods.parent);Files.write(mods,old)
        val failed=runCatching{PrismRecovery.restore(root,r){_,consume->consume(ByteArray(payload.size).inputStream())}}
        assertTrue(failed.isFailure)
        assertArrayEquals(old,Files.readAllBytes(target))
        assertTrue(PrismRecovery.restore(root,r){_,consume->consume(payload.inputStream())})
        assertArrayEquals(payload,Files.readAllBytes(target))
        assertArrayEquals(old,Files.readAllBytes(worlds))
        assertArrayEquals(old,Files.readAllBytes(mods))
        assertFalse(PrismRecovery.restore(root,r){_,_->fail("Already healthy must not download")})
        assertEquals(1,Files.list(target.parent).use{it.count()}.toInt())
    }
    @Test fun missingFileIsPublishedOnlyAfterSuccessfulVerification() {
        val root=root();val r=ref();val target=root.resolve(r.relative)
        assertTrue(runCatching{PrismRecovery.restore(root,r){_,consume->consume(byteArrayOf(1).inputStream())}}.isFailure)
        assertFalse(Files.exists(target))
        assertTrue(PrismRecovery.restore(root,r){_,consume->consume(payload.inputStream())})
        assertEquals(Status.OK,PrismRecovery.inspect(root,r))
    }
    @Test fun refusesTraversalAndSymlinksAndUntrustedHosts() {
        val root=root()
        assertNull(PrismRecovery.reference("libraries/../saves/world.jar","https://libraries.minecraft.net/a",PrismRecovery.hash(payload),payload.size.toLong(),Kind.LIBRARY))
        assertNull(PrismRecovery.reference("libraries/com/test/artifact.jar","https://libraries.minecraft.net.example.com/a",PrismRecovery.hash(payload),payload.size.toLong(),Kind.LIBRARY))
        assertNull(PrismRecovery.reference("versions/test/mods/mod.jar","https://libraries.minecraft.net/a",PrismRecovery.hash(payload),payload.size.toLong(),Kind.CLIENT))
        val r=ref();val outside=Files.createDirectory(root.resolve("outside"));Files.write(outside.resolve("artifact.jar"),payload)
        Files.createDirectories(root.resolve("libraries/com"))
        Files.createSymbolicLink(root.resolve("libraries/com/test"),outside)
        assertEquals(Status.UNSAFE,PrismRecovery.inspect(root,r))
        assertTrue(runCatching{PrismRecovery.restore(root,r){_,_->fail("Unsafe path must not download")}}.isFailure)
        assertArrayEquals(payload,Files.readAllBytes(outside.resolve("artifact.jar")))
    }
    @Test fun refusesReplacingTargetChangedWhileDownloadWasRunning() {
        val root=root();val r=ref();val target=root.resolve(r.relative)
        Files.createDirectories(target.parent);Files.write(target,byteArrayOf(1))
        val newer=byteArrayOf(2)
        assertTrue(runCatching{PrismRecovery.restore(root,r){_,consume->
            consume(payload.inputStream());Files.write(target,newer)
        }}.isFailure)
        assertArrayEquals(newer,Files.readAllBytes(target))
    }
}
