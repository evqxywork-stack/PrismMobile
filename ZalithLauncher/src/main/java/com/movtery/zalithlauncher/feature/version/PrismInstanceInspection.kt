package com.movtery.zalithlauncher.feature.version

import java.io.*
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.zip.GZIPInputStream

/**
 * Bounded, read-only NBT and log inspection. Doesn't load player inventories or world chunks
 * into memory, modify servers.dat/level.dat, or send metadata to a server.
 */
object PrismInstanceInspection {
    private const val MAX_NBT = 8 * 1024 * 1024
    private const val MAX_DEPTH = 64
    private const val MAX_COLLECTION = 100_000
    private const val MAX_SERVERS = 500
    private const val MAX_LOG = 160_000
    private const val MAX_GZIP_LOG = 32 * 1024 * 1024

    data class World(val folder: File, val name: String, val minecraftVersion: String?,
                     val lastPlayed: Long, val gameType: Int?, val readable: Boolean)
    data class Server(val name: String, val address: String)
    data class Log(val text: String, val truncated: Boolean)

    private fun safeString(value: String, max: Int): String =
        value.filterNot { it.code < 32 || it.code == 127 }.take(max).trim()

    private fun readFile(file: File): DataInputStream {
        if (!Files.isRegularFile(file.toPath(),LinkOption.NOFOLLOW_LINKS) || file.length()>MAX_NBT)
            throw IOException("NBT file too large or unavailable")
        val raw = BufferedInputStream(FileInputStream(file))
        try {
            raw.mark(2)
            val a=raw.read(); val b=raw.read()
            raw.reset()
            val payload=if(a==0x1f && b==0x8b) GZIPInputStream(raw) else raw
            val bounded=object:FilterInputStream(payload){
                var count=0
                private fun consumed(n:Int):Int{
                    if(n>0){count+=n;if(count>MAX_NBT)throw IOException("NBT exceeds read limit")}
                    return n
                }
                override fun read():Int=super.read().also{if(it>=0)consumed(1)}
                override fun read(b:ByteArray,off:Int,len:Int):Int=consumed(super.read(b,off,len))
            }
            return DataInputStream(bounded)
        }catch(e:Exception){raw.close();throw e}
    }

    private fun count(n:Int):Int {
        if(n<0 || n>MAX_COLLECTION) throw IOException("Invalid NBT collection length")
        return n
    }

    private fun discard(input:DataInputStream,n:Long){
        if(n<0 || n>MAX_NBT) throw IOException("NBT payload exceeds read limit")
        val b=ByteArray(minOf(4096,n.toInt()).coerceAtLeast(1))
        var left=n
        while(left>0){val read=minOf(left,b.size.toLong()).toInt(); input.readFully(b,0,read);left-=read}
    }

    /** Consume a tag with bounded depth; large arrays are streamed, not allocated. */
    private fun skip(input:DataInputStream,tag:Int,depth:Int){
        if(depth>MAX_DEPTH)throw IOException("NBT nesting limit")
        when(tag){
            1->{input.readByte()}
            2->{input.readShort()}
            3,5->{input.readInt()}
            4,6->{input.readLong()}
            7->discard(input,input.readInt().toLong())
            8->discard(input,input.readUnsignedShort().toLong())
            9->{val t=input.readUnsignedByte();val n=count(input.readInt());if(t==0&&n!=0)throw IOException("Invalid list");repeat(n){skip(input,t,depth+1)}}
            10->compound(input,depth+1){_,t->skip(input,t,depth+1)}
            11->discard(input,input.readInt().toLong()*4)
            12->discard(input,input.readInt().toLong()*8)
            else->throw IOException("Invalid NBT type")
        }
    }

    private fun compound(input:DataInputStream,depth:Int,entry:(String,Int)->Unit) {
        if(depth>MAX_DEPTH)throw IOException("NBT nesting limit")
        var count=0
        while(true){
            val tag=input.readUnsignedByte()
            if(tag==0)return
            if(++count>MAX_COLLECTION)throw IOException("NBT compound limit")
            entry(input.readUTF(),tag)
        }
    }

    private fun root(input:DataInputStream,entry:(String,Int)->Unit){
        if(input.readUnsignedByte()!=10)throw IOException("Invalid NBT root")
        input.readUTF()
        compound(input,0,entry)
    }

    fun readWorld(folder:File):World{
        val fallback=World(folder,folder.name,null,folder.lastModified(),null,false)
        return runCatching{
            var name=""
            var version:String?=null
            var played=0L
            var mode:Int?=null
            var hasData=false
            readFile(File(folder,"level.dat")).use{ input ->
                root(input){key,tag->
                    if(key=="Data" && tag==10){
                        hasData=true
                        compound(input,1){field,type->
                            when{
                                field=="LevelName" && type==8 -> name=safeString(input.readUTF(),250)
                                field=="LastPlayed" && type==4 -> played=input.readLong()
                                field=="GameType" && type==3 -> mode=input.readInt()
                                field=="Version" && type==10 -> compound(input,2){vk,vt->
                                    if(vk=="Name"&&vt==8)version=safeString(input.readUTF(),100).ifBlank{null}
                                    else skip(input,vt,3)
                                }
                                else->skip(input,type,2)
                            }
                        }
                    }else skip(input,tag,1)
                }
            }
            if(!hasData)throw IOException("Missing NBT world Data compound")
            World(folder,name.ifBlank{folder.name},version,played.takeIf{it>0}?:folder.lastModified(),mode,true)
        }.getOrDefault(fallback)
    }

    /** Minecraft stores named servers in servers.dat. No ping, DNS or connection is attempted. */
    @Throws(IOException::class)
    fun readServers(file:File):List<Server> {
        if(!file.exists())return emptyList()
        val servers=mutableListOf<Server>()
        var hasServers=false
        readFile(file).use{input->
            root(input){key,tag->
                if(key=="servers" && tag==9){
                    hasServers=true
                    val type=input.readUnsignedByte();val n=count(input.readInt())
                    if(type!=10 && !(n==0&&type==0))throw IOException("Invalid server list")
                    repeat(n){
                        var name="";var address=""
                        compound(input,2){k,t->
                            when{
                                k=="name"&&t==8 -> name=safeString(input.readUTF(),250)
                                k=="ip"&&t==8 -> address=safeString(input.readUTF(),2048)
                                else -> skip(input,t,3)
                            }
                        }
                        if(address.isNotEmpty()&&servers.size<MAX_SERVERS)
                            servers+=Server(name.ifBlank{address},address)
                    }
                }else skip(input,tag,1)
            }
        }
        if(!hasServers)throw IOException("Missing NBT server list")
        return servers
    }

    /** Bounded UTF-8 tail, including gzip logs; latest text rather than startup-only prefix. */
    @Throws(IOException::class)
    fun readLog(file:File):Log {
        if(!Files.isRegularFile(file.toPath(),LinkOption.NOFOLLOW_LINKS)) return Log("",false)
        val data:ByteArray
        val truncated:Boolean
        if(file.name.endsWith(".gz",true)){
            val ring=ByteArray(MAX_LOG);var total=0L
            GZIPInputStream(BufferedInputStream(FileInputStream(file))).use{input->
                val chunk=ByteArray(8192)
                while(true){
                    val read=input.read(chunk)
                    if(read<0)break
                    if(total+read>MAX_GZIP_LOG)throw IOException("Compressed log exceeds viewing limit")
                    val pos=(total%MAX_LOG).toInt()
                    val first=minOf(read,MAX_LOG-pos)
                    chunk.copyInto(ring,pos,0,first)
                    if(first<read)chunk.copyInto(ring,0,first,read)
                    total+=read
                }
            }
            truncated=total>MAX_LOG
            data=if(truncated){val pos=(total%MAX_LOG).toInt();ring.copyOfRange(pos,MAX_LOG)+ring.copyOfRange(0,pos)}
                else ring.copyOf(total.toInt())
        }else{
            RandomAccessFile(file,"r").use{r->
                val len=r.length()
                val start=(len-MAX_LOG).coerceAtLeast(0)
                data=ByteArray((len-start).toInt())
                r.seek(start);r.readFully(data)
                truncated=start>0
            }
        }
        val offset=if(truncated) data.indexOf(10.toByte()).takeIf{it>=0}?.plus(1)?:0 else 0
        return Log(String(data,offset,data.size-offset,Charsets.UTF_8),truncated)
    }
}
