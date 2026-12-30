package com.movtery.zalithlauncher.feature.version

import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.*
import java.util.zip.GZIPOutputStream

class PrismInstanceInspectionTest {
    @get:Rule val folder=TemporaryFolder()
    private fun DataOutputStream.tag(type:Int,key:String){writeByte(type);writeUTF(key)}
    private fun DataOutputStream.root(){tag(10,"")}
    private fun DataOutputStream.string(key:String,value:String){tag(8,key);writeUTF(value)}
    private fun world(file:File){
        DataOutputStream(GZIPOutputStream(file.outputStream())).use{out->with(out){
            root()
            tag(10,"Data")
            string("LevelName","Forest")
            tag(4,"LastPlayed");writeLong(123456789L)
            tag(3,"GameType");writeInt(1)
            tag(7,"Ignored");writeInt(8192);write(ByteArray(8192))
            tag(10,"Version");string("Name","26.3");writeByte(0)
            writeByte(0)
            writeByte(0)
        }}
    }
    @Test fun gzipLevelDataAndCorruptWorld(){
        val dir=folder.newFolder("test")
        world(File(dir,"level.dat"))
        val result=PrismInstanceInspection.readWorld(dir)
        assertTrue(result.readable)
        assertEquals("Forest",result.name)
        assertEquals("26.3",result.minecraftVersion)
        assertEquals(123456789L,result.lastPlayed)
        assertEquals(1,result.gameType)
        File(dir,"level.dat").writeText("corrupted")
        val invalid=PrismInstanceInspection.readWorld(dir)
        assertFalse(invalid.readable);assertEquals(dir.name,invalid.name)
        DataOutputStream(GZIPOutputStream(File(dir,"level.dat").outputStream())).use{it.root();it.writeByte(0)}
        assertFalse(PrismInstanceInspection.readWorld(dir).readable)
    }
    @Test fun localServerListAndMalformedNbtBounded(){
        val file=folder.newFile("servers.dat")
        DataOutputStream(file.outputStream()).use{out->with(out){
            root();tag(9,"servers");writeByte(10);writeInt(2)
            string("name","Test server");string("ip","localhost:25565")
            tag(7,"iconData");writeInt(4);writeInt(1);writeByte(0)
            string("name","Friend");string("ip","example.invalid");writeByte(0)
            writeByte(0)
        }}
        val entries=PrismInstanceInspection.readServers(file)
        assertEquals(listOf("Test server","Friend"),entries.map{it.name})
        assertEquals("localhost:25565",entries[0].address)
        DataOutputStream(file.outputStream()).use{out->with(out){
            root();tag(9,"servers");writeByte(10);writeInt(Int.MAX_VALUE)
        }}
        assertThrows(IOException::class.java){PrismInstanceInspection.readServers(file)}
        DataOutputStream(file.outputStream()).use{it.root();it.writeByte(0)}
        assertThrows(IOException::class.java){PrismInstanceInspection.readServers(file)}
    }
    @Test fun recentTextAndCompressedLogTail(){
        val text="BEGIN_ABC\n"+"line 1234567890\n".repeat(15000)+"LAST_TOKEN\n"
        val current=folder.newFile("latest.log").apply{writeText(text)}
        val gz=folder.newFile("old.log.gz")
        GZIPOutputStream(gz.outputStream()).use{it.write(text.toByteArray())}
        listOf(current,gz).forEach{file->
            val result=PrismInstanceInspection.readLog(file)
            assertTrue(result.truncated)
            assertFalse(result.text.contains("BEGIN_ABC"))
            assertTrue(result.text.endsWith("LAST_TOKEN\n"))
            assertTrue(result.text.length<=160000)
        }
    }
}
