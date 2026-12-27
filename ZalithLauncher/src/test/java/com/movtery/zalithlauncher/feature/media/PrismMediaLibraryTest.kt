package com.movtery.zalithlauncher.feature.media

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PrismMediaLibraryTest {
    @get:Rule val tmp=TemporaryFolder()
    @Test fun onlyDirectRegularImagesAndMatchingRecordingsAreListed(){
        val game=tmp.newFolder("game")
        val dir=File(game,"screenshots").apply{mkdir()}
        File(dir,"first.png").writeText("one")
        File(dir,"second.jpg").writeText("two")
        File(dir,"secret.txt").writeText("not media")
        val nested=File(dir,"unrelated").apply{mkdir()};File(nested,"nested.png").writeText("nested")
        val outside=tmp.newFile("outside.png")
        Files.createSymbolicLink(File(dir,"linked.png").toPath(),outside.toPath())
        val result=PrismMediaLibrary.screenshots(game).entries
        assertEquals(setOf("first.png","second.jpg"),result.map{it.name}.toSet())
        val recording=tmp.newFolder("recording")
        File(recording,"DotCraft_2026_test.mp4").writeText("video")
        File(recording,"Other_app.mp4").writeText("video")
        assertEquals(listOf("DotCraft_2026_test.mp4"),PrismMediaLibrary.listLocal(recording,PrismMediaLibrary.Kind.RECORDING).entries.map{it.name})
    }
    @Test fun changedAndEscapingEntriesAreRejectedBeforeOpeningOrDeletion(){
        val game=tmp.newFolder("game")
        val dir=File(game,"screenshots").apply{mkdir()}
        val image=File(dir,"one.png").apply{writeText("first")}
        val entry=PrismMediaLibrary.screenshots(game).entries.single()
        assertEquals(image.canonicalFile,PrismMediaLibrary.checkedFile(entry))
        image.appendText("changed")
        assertThrows(java.io.IOException::class.java){PrismMediaLibrary.checkedFile(entry)}
        val outside=tmp.newFile("outside.png").apply{writeText("outside")}
        val fresh=PrismMediaLibrary.screenshots(game).entries.single()
        assertThrows(java.io.IOException::class.java){PrismMediaLibrary.checkedFile(fresh.copy(name=outside.name,file=outside,size=outside.length(),modified=outside.lastModified()))}
        assertEquals("outside",outside.readText())
    }
    @Test fun screenshotFolderSymlinkIsNotFollowed(){
        val game=tmp.newFolder("game")
        val outside=tmp.newFolder("private")
        File(outside,"token.png").writeText("private")
        Files.createSymbolicLink(File(game,"screenshots").toPath(),outside.toPath())
        assertTrue(PrismMediaLibrary.screenshots(game).entries.isEmpty())
    }
}
