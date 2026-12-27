package com.movtery.zalithlauncher.feature.server

import java.io.*
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Lossless bounded NBT mutation: retain every unknown root/entry tag and hidden server.
 * Never overwrite a file that has changed since opening this catalog. */
object ServerCatalog {
    private const val MAX=8*1024*1024
    private const val MAX_ENTRIES=500
    private const val MAX_TAGS=100000
    internal data class Tag(val type:Int,val name:String,val raw:ByteArray,val payload:ByteArray)
    class Entry internal constructor(internal val tags:List<Tag>) {
        val name:String get()=string("name").ifBlank{address}
        val address:String get()=string("ip")
        val hidden:Boolean get()=tags.firstOrNull{it.name=="hidden"&&it.type==1}?.payload?.firstOrNull()?.toInt()?.let{it!=0}==true
        private fun string(key:String):String=tags.firstOrNull{it.name==key&&it.type==8}
            ?.let{DataInputStream(it.payload.inputStream()).readUTF()}.orEmpty()
        internal fun withValues(name:String,address:String):Entry {
            fun checked(name:String,address:String):Pair<String,String> {
                val parsed=ServerAddress.parse(address)
                val label=name.trim()
                require(label.length in 1..250 && label.none{it.isISOControl()}){"Invalid server name"}
                return label to parsed.external
            }
            val (label,host)=checked(name,address)
            var foundName=false;var foundIp=false
            val fields=tags.mapNotNull{tag->when(tag.name){
                "name"->if(foundName)null else stringTag("name",label).also{foundName=true}
                "ip"->if(foundIp)null else stringTag("ip",host).also{foundIp=true}
                // Stale icon describes another address. Preserve all unrelated fields.
                "icon"->if(host!=this.address)null else tag
                else->tag
            }}.toMutableList()
            if(!foundName)fields+=stringTag("name",label)
            if(!foundIp)fields+=stringTag("ip",host)
            return Entry(fields)
        }
    }
    class Model internal constructor(internal val old:ByteArray?,internal val zipped:Boolean,internal val rootName:String,
                                     internal val root:List<Tag>,val entries:List<Entry>){
        fun add(name:String,address:String):Model {
            require(entries.size<MAX_ENTRIES){"Server list limit"}
            return withEntries(entries+Entry(emptyList()).withValues(name,address))
        }
        fun edit(entry:Entry,name:String,address:String):Model{
            require(entry in entries&&!entry.hidden){"Server unavailable"}
            return withEntries(entries.map{if(it===entry)it.withValues(name,address)else it})
        }
        fun remove(entry:Entry):Model{
            require(entry in entries&&!entry.hidden){"Server unavailable"}
            return withEntries(entries.filterNot{it===entry})
        }
        private fun withEntries(value:List<Entry>)=Model(old,zipped,rootName,root,value)
    }

    private fun stringTag(name:String,value:String):Tag = tag(8,name,encode{it.writeUTF(value)})
    private fun tag(type:Int,name:String,payload:ByteArray)=Tag(type,name,encode{
        it.writeByte(type);it.writeUTF(name);it.write(payload)
    },payload)
    private fun encode(write:(DataOutputStream)->Unit):ByteArray {
        val bytes=ByteArrayOutputStream()
        DataOutputStream(bytes).use(write)
        require(bytes.size()<=MAX){"NBT size exceeds limit"}
        return bytes.toByteArray()
    }
    private fun boundedRead(stream:InputStream):ByteArray {
        val out=ByteArrayOutputStream()
        val buffer=ByteArray(8192)
        while(true){
            val n=stream.read(buffer)
            if(n<0)break
            if(out.size()+n>MAX)throw IOException("NBT size exceeds limit")
            out.write(buffer,0,n)
        }
        return out.toByteArray()
    }
    private fun raw(file:File):ByteArray? {
        val path=file.toPath()
        if(!Files.exists(path,LinkOption.NOFOLLOW_LINKS))return null
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||file.length()>MAX)throw IOException("Invalid servers.dat")
        return FileInputStream(file).use(::boundedRead)
    }
    private fun location(game:File):File {
        if(!Files.isDirectory(game.toPath(),LinkOption.NOFOLLOW_LINKS))throw IOException("Invalid instance directory")
        return File(game.canonicalFile,"servers.dat")
    }
    fun load(game:File):Model {
        val source=raw(location(game))?:return Model(null,false,"",emptyList(),emptyList())
        val zipped=source.size>=2&&source[0]==0x1f.toByte()&&source[1]==0x8b.toByte()
        val content=if(zipped)GZIPInputStream(source.inputStream()).use(::boundedRead)else source
        val parser=Parser(content)
        if(parser.input.readUnsignedByte()!=10)throw IOException("Invalid NBT root")
        val name=parser.input.readUTF()
        val tags=parser.compound(0)
        if(parser.remaining!=0)throw IOException("Unexpected NBT data")
        val list=tags.singleOrNull{it.name=="servers"}?:throw IOException("Missing or duplicate server list")
        if(list.type!=9)throw IOException("Invalid server list")
        val p=Parser(list.payload)
        val type=p.input.readUnsignedByte()
        val size=p.input.readInt()
        if(size !in 0..MAX_ENTRIES || (type!=10 && !(size==0&&type==0)))throw IOException("Server list exceeds limit or invalid")
        val entries=List(size){Entry(p.compound(0))}
        if(p.remaining!=0)throw IOException("Invalid server list")
        return Model(source,zipped,name,tags,entries)
    }

    /** Caller must hold game stopped and no installation task. Atomic rename fails closed. */
    @Synchronized fun save(game:File,model:Model){
        val file=location(game)
        fun unchanged():Boolean {
            val current=raw(file)
            return if(model.old==null)current==null else current?.contentEquals(model.old)==true
        }
        if(!unchanged())throw IOException("servers.dat changed. Reload first.")
        val payload=encode{out->
            out.writeByte(10);out.writeUTF(model.rootName)
            val list=tag(9,"servers",encode{data->
                data.writeByte(10);data.writeInt(model.entries.size)
                model.entries.forEach{entry->entry.tags.forEach{data.write(it.raw)};data.writeByte(0)}
            })
            var replaced=false
            model.root.forEach{
                if(it.name=="servers"){out.write(list.raw);replaced=true}else out.write(it.raw)
            }
            if(!replaced)out.write(list.raw)
            out.writeByte(0)
        }
        val result=if(model.zipped)ByteArrayOutputStream().also{dest->GZIPOutputStream(dest).use{it.write(payload)}}.toByteArray() else payload
        if(result.size>MAX)throw IOException("NBT exceeds size limit")
        val temp=Files.createTempFile(file.parentFile!!.toPath(),".prism-servers-",".dat").toFile()
        try {
            FileOutputStream(temp).use{out->out.write(result);out.fd.sync()}
            if(!unchanged())throw IOException("servers.dat changed. Reload first.")
            Files.move(temp.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
        }finally{temp.delete()}
    }

    /** Keep each raw tag byte-for-byte; the parser never creates object graphs for nested unknown tags. */
    private class Parser(private val bytes:ByteArray){
        private val stream=ByteArrayInputStream(bytes)
        val input=DataInputStream(stream)
        val remaining:Int get()=stream.available()
        private val pos:Int get()=bytes.size-remaining
        private var tags=0
        fun compound(depth:Int):List<Tag>{
            if(depth>32)throw IOException("NBT depth limit")
            val result=mutableListOf<Tag>()
            while(true){
                val start=pos
                val type=input.readUnsignedByte()
                if(type==0)return result
                if(++tags>MAX_TAGS)throw IOException("NBT tag limit")
                val name=input.readUTF()
                val payloadStart=pos
                skip(type,depth+1)
                result+=Tag(type,name,bytes.copyOfRange(start,pos),bytes.copyOfRange(payloadStart,pos))
            }
        }
        private fun discard(n:Long) {
            if(n<0||n>remaining)throw IOException("Invalid NBT length")
            if(input.skipBytes(n.toInt())!=n.toInt())throw EOFException()
        }
        private fun skip(type:Int,depth:Int){
            if(depth>32)throw IOException("NBT depth limit")
            when(type){
                1->discard(1);2->discard(2);3,5->discard(4);4,6->discard(8)
                7->discard(input.readInt().toLong());8->discard(input.readUnsignedShort().toLong())
                9->{
                    val child=input.readUnsignedByte();val n=input.readInt()
                    if(n !in 0..MAX_TAGS || child !in 0..12 || child==0&&n!=0)throw IOException("NBT collection limit")
                    repeat(n){skip(child,depth+1)}
                }
                10->while(true){
                    val child=input.readUnsignedByte();if(child==0)break
                    if(++tags>MAX_TAGS)throw IOException("NBT tag limit")
                    input.readUTF();skip(child,depth+1)
                }
                11->discard(input.readInt().toLong()*4);12->discard(input.readInt().toLong()*8)
                else->throw IOException("Invalid NBT type")
            }
        }
    }
}
