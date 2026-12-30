package com.movtery.zalithlauncher.feature.mod

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import net.kdt.pojavlaunch.modloaders.modpacks.api.ApiHandler
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A read-only recipe exporter. It never bundles third-party JARs, worlds, or configs.
 * Format: https://support.modrinth.com/en/articles/8802351-modrinth-modpack-format-mrpack
 * Hash resolution: https://docs.modrinth.com/api/operations/versionsfromhashes/
 */
object PrismPackWorkshop {
    private const val MAX_FILES = 1000
    private const val HASH_BUDGET = 2L * 1024 * 1024 * 1024
    private const val LOCK_LIMIT = 1024 * 1024
    private val loaders = mapOf("fabric" to "fabric-loader", "quilt" to "quilt-loader", "forge" to "forge", "neoforge" to "neoforge")
    private val hashPattern = Regex("[0-9a-f]{128}")
    private val idPattern = Regex("[A-Za-z0-9]{1,32}")
    private val versionPattern = Regex("[A-Za-z0-9][A-Za-z0-9._+\\-]{0,127}")
    private val provided = setOf("minecraft","java","fabricloader","quilt_loader","forge","neoforge","fml","mcp","liteloader")
    enum class PinState { NONE, PINNED, CHANGED, UNREADABLE }
    enum class DependencyState { PROVIDED, ENABLED, DISABLED, MISSING }
    data class Fingerprint(val file:String, val size:Long, val sha1:String, val sha512:String, val modified:Long)
    data class Dependency(val owner:String,val id:String,val state:DependencyState,val providers:List<String>)
    data class Entry(val jar:PrismModAudit.Jar,val fingerprint:Fingerprint?,val pin:PinState,val dependencies:List<Dependency>)
    data class Snapshot(val entries:List<Entry>, val issues:List<PrismModAudit.Issue>,
                        val pins:Map<String,String>, val missingPins:List<String>, val incomplete:Boolean) {
        val enabled get()=entries.filter{it.jar.enabled}
    }
    data class Profile(val game:String?, val loader:String?, val loaderVersion:String?, val unsupportedComponents:Boolean=false)
    data class Resolved(val fingerprint:Fingerprint,val url:String)
    data class Recipe(val bytes:ByteArray,val count:Int,val excludedDisabled:Int)
    class Blocked(val reason:Reason,val files:List<String> = emptyList()):IOException(reason.name)
    enum class Reason { PROFILE, EMPTY, INCOMPLETE, DEPENDENCIES, LOCK_CHANGED, UNRECOGNIZED, NETWORK, MOD_CHANGED, INVALID_LABELS }

    fun baseName(file:String)=if(file.endsWith(".jar.disabled",true))file.dropLast(".disabled".length) else file
    fun safeName(name:String):Boolean = name.length in 5..240 && name.endsWith(".jar",true) &&
        name.none{it<' '||it=='/'||it=='\\'||it==':'||it=='\u007f'} &&
        !name.contains("..") && !name.startsWith(".") && name.trim()==name
    private fun JsonObject.string(key:String)=get(key)?.takeIf{it.isJsonPrimitive&&it.asJsonPrimitive.isString}?.asString
    private fun JsonObject.obj(key:String)=get(key)?.takeIf{it.isJsonObject}?.asJsonObject
    private fun JsonObject.array(key:String)=get(key)?.takeIf{it.isJsonArray}?.asJsonArray
    private fun JsonObject.strings(key:String)=array(key)?.mapNotNull{it.takeIf{v->v.isJsonPrimitive&&v.asJsonPrimitive.isString}?.asString}.orEmpty()
    private fun jsonArray(values:List<String>)=JsonArray().apply{values.forEach{add(it)}}
    private fun interrupted(){if(Thread.currentThread().isInterrupted)throw InterruptedException()}

    fun fingerprint(directory:File,file:File):Fingerprint {
        require(PrismModAudit.isModFile(file)&&safeName(baseName(file.name))&&file.parentFile?.canonicalFile==directory.canonicalFile)
        val size=file.length();val modified=file.lastModified()
        if(size<=0||size>minOf(HASH_BUDGET,Int.MAX_VALUE.toLong()))throw IOException("File size limit")
        val s1=MessageDigest.getInstance("SHA-1");val s512=MessageDigest.getInstance("SHA-512")
        var read=0L
        file.inputStream().buffered().use{input->
            val buf=ByteArray(64*1024)
            while(true){interrupted();val n=input.read(buf);if(n<0)break;read+=n;if(read>size)throw IOException("File changed");s1.update(buf,0,n);s512.update(buf,0,n)}
        }
        if(read!=size||file.length()!=size||file.lastModified()!=modified||!PrismModAudit.isModFile(file))throw IOException("File changed")
        fun hex(bytes:ByteArray)=bytes.joinToString(""){String.format(Locale.ROOT,"%02x",it.toInt()and 255)}
        return Fingerprint(file.name,size,hex(s1.digest()),hex(s512.digest()),modified)
    }

    /** Pin records belong to one instance, rather than a potentially shared game directory. */
    @Synchronized fun readPins(file:File):Map<String,String>{
        if(!file.exists())return emptyMap()
        if(!file.isFile||Files.isSymbolicLink(file.toPath())||file.length()>LOCK_LIMIT)throw IOException("Invalid lock store")
        val root=JsonParser.parseString(file.readText()).asJsonObject
        require(root.get("format")?.asInt==1)
        val pins=root.getAsJsonObject("pins")?:throw IOException("Missing pins")
        if(pins.size()>MAX_FILES)throw IOException("Pin limit")
        return pins.entrySet().associate{(name,v)->
            val hash=v.takeIf{it.isJsonPrimitive&&it.asJsonPrimitive.isString}?.asString?:throw IOException("Invalid pin")
            if(!safeName(name)||!hashPattern.matches(hash))throw IOException("Invalid pin")
            name to hash
        }
    }

    @Synchronized fun setPin(file:File,name:String,hash:String?){
        require(safeName(name));require(hash==null||hashPattern.matches(hash))
        val pins=readPins(file).toMutableMap()
        if(hash==null)pins.remove(name)else pins[name]=hash
        if(pins.size>MAX_FILES)throw IOException("Pin limit")
        val parent=file.parentFile?:throw IOException("Lock path")
        if(!parent.exists()&&!parent.mkdirs())throw IOException("Cannot create lock directory")
        if(!parent.isDirectory||Files.isSymbolicLink(parent.toPath()))throw IOException("Invalid lock directory")
        val data=JsonObject().apply{addProperty("format",1);add("pins",JsonObject().apply{pins.toSortedMap().forEach{(n,h)->addProperty(n,h)}})}
        val temp=File.createTempFile(".prism-lock-",".tmp",parent)
        try{
            temp.writeText(data.toString())
            try{Files.move(temp.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE)}
            catch(_:java.nio.file.AtomicMoveNotSupportedException){Files.move(temp.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING)}
        }finally{temp.delete()}
    }

    fun scan(directory:File,loader:String?,pinFile:File):Snapshot {
        val pins=readPins(pinFile)
        // Reject unreadable or linked mod directories rather than quietly reporting an empty pack.
        if(directory.exists()&&(!directory.isDirectory||Files.isSymbolicLink(directory.toPath())||directory.listFiles()==null))throw IOException("Mods directory unavailable")
        val audited=PrismModAudit.scan(directory,loader?.lowercase(Locale.ROOT))
        val linked=unsupportedEntries(directory)

        val ids=audited.jars.flatMap{j->(j.mods.flatMap{listOf(it.id)+it.provides}+j.embeddedIds).distinct().map{it to j}}.groupBy({it.first},{it.second})
        var budget=HASH_BUDGET
        val entries=audited.jars.map { jar->
            interrupted()
            val f=jar.file
            val h=if(f.length() in 1..budget){budget-=f.length();runCatching{fingerprint(directory,f)}.getOrNull()}else null
            val pinHash=pins[baseName(f.name)]
            val state=when{pinHash==null->PinState.NONE;h==null->PinState.UNREADABLE;h.sha512==pinHash->PinState.PINNED;else->PinState.CHANGED}
            val deps=jar.mods.flatMap{mod->mod.requires.sorted().map{id->
                val providers=ids[id].orEmpty()
                val status=when{id in provided->DependencyState.PROVIDED;providers.any{it.enabled}->DependencyState.ENABLED;providers.isNotEmpty()->DependencyState.DISABLED;else->DependencyState.MISSING}
                Dependency(mod.id,id,status,providers.map{it.file.name}.distinct())
            }}
            Entry(jar,h,state,deps)
        }
        val missing=pins.keys.filter{p->entries.none{baseName(it.jar.file.name)==p}}.sorted()
        return Snapshot(entries,audited.issues,pins,missing,audited.truncated||linked)
    }

    fun prepare(directory:File,profile:Profile,pinFile:File,name:String,versionId:String,
                post:(String,JsonObject)->JsonObject?={ endpoint,body->
                    ApiHandler("https://api.modrinth.com/v2").apply{additionalHeaders["User-Agent"]="PrismMobile/0.10.7 (Android Minecraft launcher)"}
                        .post(endpoint,body,JsonObject::class.java)
                }):Recipe {
        val loader=profile.loader?.lowercase(Locale.ROOT)
        val game=profile.game
        val loaderVersion=profile.loaderVersion
        if(profile.unsupportedComponents||game==null||!versionPattern.matches(game)||loader==null||loader !in loaders||
            loaderVersion==null||!versionPattern.matches(loaderVersion))throw Blocked(Reason.PROFILE)
        val loaderId=loaders.getValue(loader)
        if(name.isBlank()||name.length>128||name.any{it<' '}||!versionPattern.matches(versionId))throw Blocked(Reason.INVALID_LABELS)
        val snap=scan(directory,loader,pinFile)
        if(snap.incomplete)throw Blocked(Reason.INCOMPLETE)
        if(snap.enabled.isEmpty())throw Blocked(Reason.EMPTY)
        val invalid=snap.enabled.filter{it.fingerprint==null}.map{it.jar.file.name}
        if(invalid.isNotEmpty())throw Blocked(Reason.INCOMPLETE,invalid)
        val drift=snap.missingPins+snap.entries.filter{it.pin==PinState.CHANGED||it.pin==PinState.UNREADABLE}.map{it.jar.file.name}
        if(drift.isNotEmpty())throw Blocked(Reason.LOCK_CHANGED,drift)
        if(snap.issues.isNotEmpty())throw Blocked(Reason.DEPENDENCIES,snap.issues.take(100).map{it.id+(it.dependency?.let{d->" → $d"}?:"")})
        val local=snap.enabled.map{it.fingerprint!!}
        if(local.map{it.file.lowercase(Locale.ROOT)}.distinct().size!=local.size)throw Blocked(Reason.INCOMPLETE)
        val resolved=mutableListOf<Resolved>()
        val unknown=mutableListOf<String>()
        local.chunked(80).forEach{batch->
            interrupted()
            val body=JsonObject().apply{addProperty("algorithm","sha512");add("hashes",jsonArray(batch.map{it.sha512}.distinct()))}
            val answer=runCatching{post("version_files",body)}.getOrNull()?:throw Blocked(Reason.NETWORK)
            batch.forEach{f->
                val url=resolve(answer.obj(f.sha512),f,game,loader)
                if(url==null)unknown.add(f.file)else resolved.add(Resolved(f,url))
            }
        }
        if(unknown.isNotEmpty())throw Blocked(Reason.UNRECOGNIZED,unknown)
        // Ensure the exact installed bytes and enabled list have not changed during remote lookup.
        val current=PrismModAudit.list(directory).filter(PrismModAudit::isEnabled)
        if(unsupportedEntries(directory)||current.map{it.name}!=local.map{it.file}||readPins(pinFile)!=snap.pins)throw Blocked(Reason.MOD_CHANGED)
        current.zip(local).forEach{(f,before)->
            val after=runCatching{fingerprint(directory,f)}.getOrNull()
            if(after!=before)throw Blocked(Reason.MOD_CHANGED,listOf(f.name))
        }
        val index=JsonObject().apply{
            addProperty("formatVersion",1);addProperty("game","minecraft");addProperty("name",name.trim());addProperty("versionId",versionId)
            addProperty("summary","Client mod recipe; no bundled files or configuration.")
            add("dependencies",JsonObject().apply{addProperty("minecraft",game);addProperty(loaderId,loaderVersion)})
            add("files",JsonArray().apply{resolved.forEach{r->
                val f=r.fingerprint
                add(JsonObject().apply{
                    addProperty("path","mods/"+f.file)
                    add("hashes",JsonObject().apply{addProperty("sha1",f.sha1);addProperty("sha512",f.sha512)})
                    add("env",JsonObject().apply{addProperty("client","required");addProperty("server","unsupported")})
                    add("downloads",jsonArray(listOf(r.url)));addProperty("fileSize",f.size)
                })
            }})
        }
        val output=ByteArrayOutputStream()
        ZipOutputStream(output).use{zip->
            zip.putNextEntry(ZipEntry("modrinth.index.json").apply{time=0})
            zip.write(index.toString().toByteArray(Charsets.UTF_8));zip.closeEntry()
        }
        return Recipe(output.toByteArray(),resolved.size,snap.entries.size-resolved.size)
    }

    private fun unsupportedEntries(directory:File):Boolean = directory.listFiles()?.any{
        val n=it.name.lowercase(Locale.ROOT)
        (Files.isSymbolicLink(it.toPath())&&(n.endsWith(".jar")||n.endsWith(".jar.disabled")||it.isDirectory))||
            n.endsWith(".zip")||n.endsWith(".litemod")||(it.isDirectory&&!n.startsWith("."))
    }==true

    private fun resolve(version:JsonObject?,f:Fingerprint,game:String,loader:String):String? {
        version?:return null
        val id=version.string("id")?.takeIf(idPattern::matches)?:return null
        val project=version.string("project_id")?.takeIf(idPattern::matches)?:return null
        if(game !in version.strings("game_versions")||loader !in version.strings("loaders"))return null
        val matching=version.array("files")?.mapNotNull{it.takeIf{v->v.isJsonObject}?.asJsonObject}
            ?.filter { file->
                val hashes=file.obj("hashes")
                hashes?.string("sha1")?.equals(f.sha1,true)==true&&hashes?.string("sha512")?.equals(f.sha512,true)==true&&
                    file.get("size")?.takeIf{it.isJsonPrimitive&&it.asJsonPrimitive.isNumber}?.asString?.toLongOrNull()==f.size
            }.orEmpty()
        if(matching.isEmpty())return null
        return matching.mapNotNull{it.string("url")}.firstOrNull{safeCdn(it,project,id)}
    }
    private fun safeCdn(value:String,project:String,id:String):Boolean = runCatching{
        val uri=URI(value)
        uri.scheme=="https"&&uri.host=="cdn.modrinth.com"&&uri.userInfo==null&&uri.port==-1&&uri.rawQuery==null&&uri.rawFragment==null&&
            uri.rawPath.startsWith("/data/$project/versions/$id/")&&uri.rawPath.substringAfter("/data/$project/versions/$id/").isNotBlank()&&
            !uri.path.contains("..")&&!uri.path.contains('\\')
    }.getOrDefault(false)
}
