package com.movtery.zalithlauncher.feature.server

import com.google.gson.JsonParser
import java.io.*
import java.net.*
import java.util.concurrent.*
import kotlin.math.min

/** Minecraft Java 1.7+ STATUS handshake: no login, no player identity, no third-party service. */
object ServerStatus {
    private const val MAX_PACKET=128*1024
    private const val TIMEOUT=5000L
    // Android getAllByName may block in resolver; cap concurrency and wait even if DNS is broken.
    private val resolver=ThreadPoolExecutor(0,2,30,TimeUnit.SECONDS,SynchronousQueue<Runnable>(),
        ThreadFactory{r->Thread(r,"Prism server DNS").apply{isDaemon=true}})
    data class Endpoint(val host:String,val port:Int)
    data class Result(val version:String?,val online:Int?,val max:Int?,val latencyMs:Long?,val protocol:Int?)
    fun ping(address:ServerAddress,redirect:Endpoint?=null):Result {
        val deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(TIMEOUT)
        fun remaining():Int=(TimeUnit.NANOSECONDS.toMillis(deadline-System.nanoTime())).coerceAtMost(TIMEOUT).toInt().also{
            if(it<=0)throw SocketTimeoutException("Server timed out")
        }
        val destination=redirect?:Endpoint(address.host,address.port)
        val f=resolver.submit<InetAddress>{InetAddress.getAllByName(destination.host).firstOrNull()
            ?:throw UnknownHostException(destination.host)}
        val ip=try{f.get(remaining().toLong(),TimeUnit.MILLISECONDS)}finally{f.cancel(true)}
        Socket().use{socket->
            socket.connect(InetSocketAddress(ip,destination.port),remaining())
            socket.tcpNoDelay=true
            val out=DataOutputStream(socket.getOutputStream())
            val base=socket.getInputStream()
            val guarded=object:FilterInputStream(base) {
                override fun read():Int{socket.soTimeout=remaining();return super.read()}
                override fun read(b:ByteArray,off:Int,len:Int):Int{socket.soTimeout=remaining();return super.read(b,off,len)}
            }
            val input=DataInputStream(guarded)
            send(out){
                writeVarInt(it,0);writeVarInt(it,-1) // unknown protocol for status
                val host=address.host.toByteArray(Charsets.UTF_8)
                writeVarInt(it,host.size);it.write(host);it.writeShort(address.port);writeVarInt(it,1)
            }
            send(out){writeVarInt(it,0)}
            val response=packet(input)
            if(readVarInt(response)!=0)throw IOException("Unexpected status packet")
            val length=readVarInt(response)
            if(length<1||length>MAX_PACKET||length!=response.available())throw IOException("Invalid status JSON length")
            val json=ByteArray(length).also(response::readFully).toString(Charsets.UTF_8)
            val root=JsonParser.parseString(json).asJsonObject
            val version=runCatching{root.getAsJsonObject("version")}.getOrNull()
            val players=runCatching{root.getAsJsonObject("players")}.getOrNull()
            fun number(obj:com.google.gson.JsonObject?,field:String):Int?=
                runCatching{obj?.get(field)?.asInt}.getOrNull()?.takeIf{it>=0}
            val versionName=runCatching{version?.get("name")?.asString}.getOrNull()
                ?.filterNot{it.isISOControl()}?.take(100)
            val echo=System.nanoTime()
            val latency=runCatching{
                send(out){writeVarInt(it,1);it.writeLong(echo)}
                val pong=packet(input)
                if(readVarInt(pong)!=1||pong.available()!=8||pong.readLong()!=echo)throw IOException("Invalid pong")
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-echo).coerceAtLeast(0)
            }.getOrNull()
            return Result(versionName,number(players,"online"),number(players,"max"),latency,number(version,"protocol"))
        }
    }
    private fun send(out:DataOutputStream,payload:(DataOutputStream)->Unit){
        val bytes=ByteArrayOutputStream().also{b->DataOutputStream(b).use(payload)}.toByteArray()
        writeVarInt(out,bytes.size);out.write(bytes);out.flush()
    }
    private fun packet(input:DataInputStream):DataInputStream{
        val n=readVarInt(input)
        if(n !in 1..MAX_PACKET)throw IOException("Invalid packet size")
        return DataInputStream(ByteArray(n).also(input::readFully).inputStream())
    }
    internal fun writeVarInt(out:DataOutputStream,value:Int){
        var n=value
        while(n and 0xffffff80.toInt()!=0){out.writeByte((n and 0x7f) or 0x80);n=n ushr 7}
        out.writeByte(n)
    }
    internal fun readVarInt(input:DataInputStream):Int{
        var output=0
        repeat(5){i->
            val b=input.readUnsignedByte()
            if(i==4&&b and 0xf0!=0)throw IOException("Invalid VarInt")
            output=output or ((b and 0x7f) shl (7*i))
            if(b and 0x80==0)return output
        }
        throw IOException("VarInt exceeds 5 bytes")
    }
}
