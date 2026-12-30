package com.movtery.zalithlauncher.feature.recording
import java.io.File
import com.movtery.zalithlauncher.feature.media.PrismMediaLibrary
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LegacyRecordingOutputTest{
    @get:Rule val tmp=TemporaryFolder()
    @Test fun onlyPublishedRecordingAppearsAndCollisionPreservesExisting(){
        val folder=tmp.newFolder("movies")
        val name="DotCraft_test.mp4"
        val part=LegacyRecordingOutput.partial(folder,name).apply{writeText("video")}
        assertTrue(PrismMediaLibrary.listLocal(folder,PrismMediaLibrary.Kind.RECORDING).entries.isEmpty())
        val existing=File(folder,name).apply{writeText("keep")}
        assertThrows(java.nio.file.FileAlreadyExistsException::class.java){LegacyRecordingOutput.publish(part,name)}
        assertEquals("keep",existing.readText());assertTrue(part.isFile)
        existing.delete()
        val published=LegacyRecordingOutput.publish(part,name)
        assertFalse(part.exists());assertEquals("video",published.readText())
        assertEquals(listOf(name),PrismMediaLibrary.listLocal(folder,PrismMediaLibrary.Kind.RECORDING).entries.map{it.name})
    }
}
