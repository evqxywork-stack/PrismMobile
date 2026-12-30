package com.movtery.zalithlauncher.feature.files

import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PrismFileOperationsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val ops = PrismFileOperations

    @Test fun folderFirstAndFolderPickerFilters() {
        val dir=tmp.newFolder("instance"); val root=ops.root(dir)
        File(dir,"a.txt").writeText("42"); val folder=File(dir,"worlds").apply{mkdir()}
        assertEquals(listOf("worlds","a.txt"),ops.list(root,dir,true,true).entries.map{it.file.name})
        assertEquals(2L,ops.list(root,dir,true,true).entries.last().size)
        assertEquals(listOf("worlds"),ops.list(root,dir,false,true).entries.map{it.file.name})
        assertEquals(".",ops.relative(root,dir));assertEquals("./worlds",ops.relative(root,folder))
    }

    @Test fun blocksSiblingTraversalAndLinks() {
        val dir=tmp.newFolder("instance");val outside=tmp.newFolder("instance-secret")
        val root=ops.root(dir)
        File(outside,"token").writeText("outside")
        val link=File(dir,"link"); Files.createSymbolicLink(link.toPath(),outside.toPath())
        assertThrows(IOException::class.java){ops.resolve(root,outside,true)}
        assertThrows(IOException::class.java){ops.resolve(root,File(dir,"../instance-secret"),true)}
        assertThrows(IOException::class.java){ops.resolve(root,link,true)}
        assertThrows(IOException::class.java){ops.createFolder(root,dir,"link/nested")}
        assertEquals(PrismFileOperations.Kind.LINK,ops.list(root,dir,true,true).entries.single().kind)
    }

    @Test fun importsAndRenamesWithoutOverwriting() {
        val dir=tmp.newFolder("instance");val root=ops.root(dir)
        val original=File(dir,"options.txt").apply{writeText("keep")}
        val copy=ops.importFile(root,dir,"options.txt","new".byteInputStream())
        assertEquals("keep",original.readText());assertEquals("new",copy.readText())
        assertEquals("options (1).txt",copy.name)
        assertThrows(IOException::class.java){ops.rename(root,copy,original.name)}
        assertThrows(IOException::class.java){ops.importFile(root,dir,"../escape.txt","x".byteInputStream())}
        assertEquals("new",ops.rename(root,copy,"new.txt").readText())
        assertTrue(ops.createFolder(root,dir,"worlds/one").isDirectory)
    }

    @Test fun copiesAndMovesSafely() {
        val dir=tmp.newFolder("instance");val root=ops.root(dir)
        val worlds=File(dir,"worlds").apply{mkdir()};File(worlds,"level.dat").writeText("world")
        assertThrows(IOException::class.java){ops.paste(root,worlds,dir,listOf(worlds),false)}
        val copied=ops.paste(root,dir,dir,listOf(worlds),false).single()
        assertEquals("worlds (1)",copied.name);assertEquals("world",File(copied,"level.dat").readText())
        val destination=File(dir,"other").apply{mkdir()}
        val moved=ops.paste(root,destination,dir,listOf(copied),true).single()
        assertFalse(copied.exists());assertTrue(worlds.exists());assertEquals("world",File(moved,"level.dat").readText())
    }

    @Test fun deletingSelectedTreeDoesNotFollowNestedLink() {
        val dir=tmp.newFolder("instance");val outside=tmp.newFolder("outside");val root=ops.root(dir)
        File(outside,"token").writeText("keep")
        val folder=File(dir,"world").apply{mkdir()}
        Files.createSymbolicLink(File(folder,"link").toPath(),outside.toPath())
        assertThrows(IOException::class.java){ops.paste(root,dir,dir,listOf(folder),false)}
        assertThrows(IOException::class.java){ops.delete(root,listOf(dir))}
        ops.delete(root,listOf(folder))
        assertFalse(folder.exists());assertEquals("keep",File(outside,"token").readText())
    }
}
