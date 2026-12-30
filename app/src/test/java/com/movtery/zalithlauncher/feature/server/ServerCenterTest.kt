package com.movtery.zalithlauncher.feature.server

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.*
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread

class ServerCenterTest {
    @Rule @JvmField val folder=TemporaryFolder()
    @Test fun addressAndLaunchArguments(){
        val ipv6=ServerAddress.parse("[2001:db8::1]:25566")
        assertEquals("2001:db8::1",ipv6.host)
        assertEquals(25566,ipv6.port)
        assertEquals("[2001:db8::1]:25566",ipv6.external)
        assertEquals("example.org",ServerAddress.parse("Example.ORG.").external)
        for(bad in listOf("https://server.org","server.org:0","server.org:65536","host:--abc","--server","a\n.example.org","[bad]","host name")){
            assertTrue(bad,runCatching{ServerAddress.parse(bad)}.isFailure)
        }
        assertEquals(listOf("--quickPlayMultiplayer","server.org"),ServerLaunchArgs.arguments("1.20","server.org"))
        assertEquals(listOf("--quickPlayMultiplayer","server.org:1234"),ServerLaunchArgs.arguments("26.4.1","server.org:1234"))
        assertEquals(listOf("--server","server.org","--port","1234"),ServerLaunchArgs.arguments("1.19.4","server.org:1234"))
        assertEquals(ServerLaunchArgs.Mode.LEGACY,ServerLaunchArgs.mode("23w13a"))
        assertEquals(ServerLaunchArgs.Mode.QUICK_PLAY,ServerLaunchArgs.mode("23w14a"))
        assertNull(ServerLaunchArgs.mode("unknown-future-fork"))
    }
    private fun fixture(file:File,gzip:Boolean){
        val raw=FileOutputStream(file)
        DataOutputStream(if(gzip)GZIPOutputStream(raw)else raw).use{out->
            fun tag(t:Int,n:String){out.writeByte(t);out.writeUTF(n)}
            fun string(n:String,v:String){tag(8,n);out.writeUTF(v)}
            tag(10,"root")
            tag(3,"unknownRoot");out.writeInt(7)
            tag(9,"servers");out.writeByte(10);out.writeInt(2)
            string("name","Public");string("ip","localhost:25565")
            tag(1,"acceptTextures");out.writeByte(1)
            tag(10,"unknownCompound");tag(12,"longs");out.writeInt(1);out.writeLong(123L);out.writeByte(0)
            out.writeByte(0)
            string("name","Hidden");string("ip","localhost:25566")
            tag(1,"hidden");out.writeByte(1)
            out.writeByte(0)
            out.writeByte(0)
        }
    }
    @Test fun losslessEditAddRemoveAndGzip(){
        for(gzip in listOf(false,true)){
            val game=folder.newFolder("instance-$gzip")
            val file=File(game,"servers.dat");fixture(file,gzip)
            val old=ServerCatalog.load(game)
            assertEquals(2,old.entries.size)
            val unknown=old.entries[0].tags.first{it.name=="unknownCompound"}.raw
            val root=old.root.first{it.name=="unknownRoot"}.raw
            val modified=old.edit(old.entries[0],"Renamed","example.org:25567").add("Added","localhost")
            ServerCatalog.save(game,modified)
            val loaded=ServerCatalog.load(game)
            assertEquals(gzip,loaded.zipped)
            assertEquals(listOf("Renamed","Hidden","Added"),loaded.entries.map{it.name})
            assertTrue(loaded.entries[1].hidden)
            assertArrayEquals(unknown,loaded.entries[0].tags.first{it.name=="unknownCompound"}.raw)
            assertArrayEquals(root,loaded.root.first{it.name=="unknownRoot"}.raw)
            assertEquals("example.org:25567",loaded.entries[0].address)
            assertTrue(runCatching{loaded.remove(loaded.entries[1])}.isFailure)
            ServerCatalog.save(game,loaded.remove(loaded.entries[2]))
            assertEquals(2,ServerCatalog.load(game).entries.size)
        }
    }
    @Test fun staleAndCorruptFileNeverOverwritten(){
        val game=folder.newFolder()
        val file=File(game,"servers.dat")
        val initial=ServerCatalog.load(game)
        val first=initial.add("A","localhost")
        ServerCatalog.save(game,first)
        val before=file.readBytes()
        assertTrue(runCatching{ServerCatalog.save(game,initial.add("B","localhost"))}.isFailure)
        assertArrayEquals(before,file.readBytes())
        file.writeBytes(byteArrayOf(10,0,0,9,0,7,'s'.code.toByte()))
        val corrupt=file.readBytes()
        assertTrue(runCatching{ServerCatalog.load(game)}.isFailure)
        assertArrayEquals(corrupt,file.readBytes())
    }
    @Test fun genuineLocalStatusHandshakeAndPing(){
        ServerSocket(0,1,java.net.InetAddress.getByName("127.0.0.1")).use{server->
            server.soTimeout=5000
            var failure:Throwable?=null
            val worker=thread(isDaemon=true){
                try{
                    server.accept().use{socket->
                        socket.soTimeout=5000
                        val input=DataInputStream(socket.getInputStream())
                        val out=DataOutputStream(socket.getOutputStream())
                        fun packet():DataInputStream=DataInputStream(ByteArray(ServerStatus.readVarInt(input))
                            .also(input::readFully).inputStream())
                        fun reply(cb:(DataOutputStream)->Unit){
                            val bytes=ByteArrayOutputStream().also{dest->DataOutputStream(dest).use(cb)}.toByteArray()
                            ServerStatus.writeVarInt(out,bytes.size);out.write(bytes);out.flush()
                        }
                        val handshake=packet()
                        assertEquals(0,ServerStatus.readVarInt(handshake))
                        assertEquals(-1,ServerStatus.readVarInt(handshake))
                        val host=ByteArray(ServerStatus.readVarInt(handshake)).also(handshake::readFully)
                        assertEquals("127.0.0.1",host.toString(Charsets.UTF_8))
                        assertEquals(server.localPort,handshake.readUnsignedShort())
                        assertEquals(1,ServerStatus.readVarInt(handshake))
                        assertEquals(0,ServerStatus.readVarInt(packet()))
                        val json="""{"version":{"name":"Fixture","protocol":767},"players":{"online":7,"max":20}}""".toByteArray()
                        reply{ServerStatus.writeVarInt(it,0);ServerStatus.writeVarInt(it,json.size);it.write(json)}
                        val ping=packet()
                        assertEquals(1,ServerStatus.readVarInt(ping))
                        val echo=ping.readLong()
                        reply{ServerStatus.writeVarInt(it,1);it.writeLong(echo)}
                    }
                }catch(t:Throwable){failure=t}
            }
            val result=ServerStatus.ping(ServerAddress.parse("127.0.0.1:${server.localPort}"))
            worker.join(TimeUnit.SECONDS.toMillis(6))
            failure?.let{throw AssertionError(it)}
            assertFalse(worker.isAlive)
            assertEquals("Fixture",result.version)
            assertEquals(7,result.online)
            assertEquals(20,result.max)
            assertNotNull(result.latencyMs)
        }
    }
    @Test fun malformedVarIntRejected(){
        assertTrue(runCatching{ServerStatus.readVarInt(DataInputStream(ByteArray(6){0x80.toByte()}.inputStream()))}.isFailure)
        assertTrue(runCatching{ServerStatus.readVarInt(DataInputStream(byteArrayOf(0x80.toByte(),0x80.toByte(),0x80.toByte(),0x80.toByte(),0x10).inputStream()))}.isFailure)
    }
}
