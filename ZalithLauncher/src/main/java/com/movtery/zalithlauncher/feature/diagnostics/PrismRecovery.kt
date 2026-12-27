package com.movtery.zalithlauncher.feature.diagnostics

import android.content.Context
import com.google.gson.JsonParser
import com.movtery.zalithlauncher.feature.customprofilepath.ProfilePathHome
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionConfig
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.feature.world.WorldArchives
import net.kdt.pojavlaunch.JMinecraftVersionList
import net.kdt.pojavlaunch.Tools
import java.io.*
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.*
import java.security.MessageDigest
import java.util.UUID

/** An independent, narrowly scoped integrity inspector. It never trusts a modded local
 * manifest as a download list and never rewrites local instance metadata or user files. */
object PrismRecovery {
    private const val MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
    private const val MAX_METADATA = 16 * 1024 * 1024
    private const val MAX_REFS = 100_000
    private const val MAX_FILE = 512L * 1024 * 1024
    private val hashPattern = Regex("^[a-fA-F0-9]{40}$")
    private val versionPattern = Regex("^[A-Za-z0-9._+-]{1,80}$")
    private val approvedHosts = setOf("piston-meta.mojang.com", "launchermeta.mojang.com",
        "piston-data.mojang.com", "launcher.mojang.com", "libraries.minecraft.net",
        "resources.download.minecraft.net", "repo1.maven.org", "repo.maven.apache.org")
    enum class Kind { CLIENT, LIBRARY, INDEX, ASSET }
    enum class Status { OK, MISSING, DAMAGED, UNSAFE, UNREADABLE }

    internal data class Reference(val relative:String, val url:String, val sha1:String, val size:Long, val kind:Kind)
    internal data class Finding(val reference:Reference,val status:Status)
    internal data class Official(val id:String,val sha1:String,val payload:ByteArray,val metadata:JMinecraftVersionList.Version)
    internal data class Report(val root:Path,val official:Official,val findings:List<Finding>,val skipped:Int,
                               val vanillaClientIncluded:Boolean,val selectedFolder:String){
        val repairable get()=findings.filter{it.status==Status.MISSING||it.status==Status.DAMAGED}
        val repairBytes get()=repairable.sumOf{it.reference.size}
    }
    internal data class RepairResult(val restored:Int,val alreadyGood:Int,val failures:Int,val firstFailure:String?)

    private fun sha1(input:InputStream):String {
        val digest=MessageDigest.getInstance("SHA-1")
        val b=ByteArray(64*1024)
        while(true){
            if(Thread.currentThread().isInterrupted)throw InterruptedIOException("Cancelled")
            val n=input.read(b);if(n<0)break;if(n>0)digest.update(b,0,n)
        }
        return digest.digest().joinToString(""){ "%02x".format(it.toInt() and 255) }
    }
    internal fun hash(bytes:ByteArray)=sha1(bytes.inputStream())

    internal fun validateUrl(value:String):URI {
        val uri=URI(value)
        require(uri.scheme=="https"&&uri.host in approvedHosts&&uri.userInfo==null&&uri.port==-1&&uri.fragment==null&&uri.query==null){"Untrusted official file URL"}
        return uri
    }
    private fun <T> https(url:String,maximum:Long,consume:(InputStream)->T):T {
        val connection=validateUrl(url).toURL().openConnection() as HttpURLConnection
        connection.instanceFollowRedirects=false
        connection.connectTimeout=15000
        connection.readTimeout=20000
        try{
            if(connection.responseCode!=200)throw IOException("HTTPS ${connection.responseCode}")
            if(connection.contentLengthLong>maximum)throw IOException("File exceeds declared bounds")
            return connection.inputStream.use(consume)
        }finally{connection.disconnect()}
    }
    private fun fetch(url:String,limit:Int)=https(url,limit.toLong()){ input ->
        val out=ByteArrayOutputStream(); val bytes=ByteArray(8192)
        while(true){ val n=input.read(bytes);if(n<0)break; if(out.size()+n>limit)throw IOException("Metadata too large");out.write(bytes,0,n) }
        out.toByteArray()
    }
    private fun official(id:String):Official {
        require(versionPattern.matches(id)&&id!="."&&id!=".."){"Unknown Minecraft ID"}
        val list=JsonParser.parseString(fetch(MANIFEST,MAX_METADATA).toString(Charsets.UTF_8)).asJsonObject.getAsJsonArray("versions")
        val entry=list.singleOrNull { it.asJsonObject.get("id").asString==id }?.asJsonObject
            ?:throw IOException("Version not found in official manifest")
        val expected=entry.get("sha1")?.asString.orEmpty()
        val url=entry.get("url")?.asString.orEmpty()
        require(hashPattern.matches(expected)&&validateUrl(url).host in setOf("piston-meta.mojang.com","launchermeta.mojang.com"))
        return verifyOfficial(id,expected,fetch(url,MAX_METADATA))
    }
    internal fun verifyOfficial(id:String,expected:String,payload:ByteArray):Official {
        require(versionPattern.matches(id)&&id!="."&&id!=".."&&payload.size in 1..MAX_METADATA&&hashPattern.matches(expected)&&hash(payload).equals(expected,true)){"Official metadata integrity failed"}
        val metadata=Tools.GLOBAL_GSON.fromJson(payload.toString(Charsets.UTF_8),JMinecraftVersionList.Version::class.java)
            ?:throw IOException("Missing official metadata")
        require(metadata.id==id&&metadata.inheritsFrom.isNullOrBlank()&&!metadata.mainClass.isNullOrBlank()){"Not an independent official Minecraft version"}
        val client=metadata.downloads?.get("client")?:throw IOException("No official client")
        require(reference("versions/$id/$id.jar",client.url,client.sha1,client.size.toLong(),Kind.CLIENT)!=null){"Incomplete official client metadata"}
        return Official(id,expected,payload,metadata)
    }
    internal fun reference(relative:String,url:String?,sha:String?,size:Long,kind:Kind):Reference? {
        if(url.isNullOrBlank()||sha.isNullOrBlank()||!hashPattern.matches(sha)||size !in 0..MAX_FILE)return null
        if(runCatching{validateUrl(url)}.isFailure || !safeRelative(relative,kind))return null
        return Reference(relative,url,sha.lowercase(),size,kind)
    }
    private fun safeRelative(value:String,kind:Kind):Boolean {
        val pieces=value.split('/')
        if(value.length>1024||pieces.size>64||pieces.any{it.isBlank()||it=="."||it==".."||it.length>255||
            it.any{c->c=='\\'||c==':'||c.code<32}})return false
        return when(kind){
            Kind.CLIENT->pieces.size==3&&pieces[0]=="versions"&&pieces[2]=="${pieces[1]}.jar"
            Kind.LIBRARY->pieces.size>=4&&pieces[0]=="libraries"&&pieces.last().endsWith(".jar")
            Kind.INDEX->pieces.size==3&&pieces[0]=="assets"&&pieces[1]=="indexes"&&pieces[2].endsWith(".json")
            Kind.ASSET->pieces.size==4&&pieces[0]=="assets"&&pieces[1]=="objects"&&hashPattern.matches(pieces[3])&&pieces[2]==pieces[3].take(2)
        }
    }
    private fun safeTarget(root:Path,ref:Reference,createParents:Boolean=false):Path {
        if(!safeRelative(ref.relative,ref.kind)||!Files.isDirectory(root,LinkOption.NOFOLLOW_LINKS)||root.toRealPath()!=root)throw IOException("Unsafe game root")
        var path=root
        val pieces=ref.relative.split('/')
        for((i,part) in pieces.withIndex()){
            path=path.resolve(part)
            if(Files.isSymbolicLink(path))throw UnsafePath()
            if(i<pieces.lastIndex){
                if(createParents&&!Files.exists(path,LinkOption.NOFOLLOW_LINKS))Files.createDirectory(path)
                if(Files.exists(path,LinkOption.NOFOLLOW_LINKS)&&!Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS))throw UnsafePath()
            }else if(Files.exists(path,LinkOption.NOFOLLOW_LINKS)&&!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))throw UnsafePath()
        }
        return path
    }
    private class UnsafePath:IOException()
    internal fun inspect(root:Path,ref:Reference):Status {
        return try{
            val target=safeTarget(root,ref)
            if(!Files.exists(target,LinkOption.NOFOLLOW_LINKS))Status.MISSING
            else if(Files.size(target)!=ref.size)Status.DAMAGED
            else if(Files.newInputStream(target,LinkOption.NOFOLLOW_LINKS).use(::sha1).equals(ref.sha1,true))Status.OK
            else Status.DAMAGED
        }catch(e:UnsafePath){Status.UNSAFE}catch(e:InterruptedIOException){throw e}catch(e:Exception){Status.UNREADABLE}
    }

    /** Fetch official metadata only after the user requests scanning. Shared game cache paths
     * are read-only here. Skip launcher-patched libraries and old virtual user resource paths. */
    private data class Source(val root:Path,val folder:String,val bytes:ByteArray?,val id:String)
    private fun sourceInfo(source:Version):Source {
        val root=File(ProfilePathHome.getGameHome()).canonicalFile.toPath()
        require(Files.isDirectory(root,LinkOption.NOFOLLOW_LINKS)){"Game directory unavailable"}
        val instance=source.getVersionPath().toPath()
        val folder=source.getVersionName()
        require(!Files.isSymbolicLink(instance)&&instance.toRealPath().parent==root.resolve("versions").toRealPath()){"Selected instance outside current versions directory"}
        val local=instance.resolve("$folder.json")
        val bytes=if(Files.isRegularFile(local,LinkOption.NOFOLLOW_LINKS)&&Files.size(local) in 1..MAX_METADATA.toLong())
            Files.readAllBytes(local) else null
        val parsed=bytes?.let { runCatching { Tools.GLOBAL_GSON.fromJson(it.toString(Charsets.UTF_8),JMinecraftVersionList.Version::class.java) }.getOrNull() }
        val meta=VersionsManager.getZalithVersionPath(source).toPath()
        val info=meta.resolve("VersionInfo.json")
        val base=if(!Files.isSymbolicLink(meta)&&Files.isRegularFile(info,LinkOption.NOFOLLOW_LINKS)&&Files.size(info)<65536)source.getVersionInfo()?.minecraftVersion?.takeIf{it.isNotBlank()} else null
        val id=base?:parsed?.inheritsFrom?.takeIf{it.isNotBlank()}?:parsed?.id?:throw IOException("Minecraft base version is unknown")
        return Source(root,folder,bytes,id)
    }
    internal fun scan(context:Context,source:Version,progress:(Int,Int)->Unit={_,_->}):Report {
        WorldArchives.requireGameStopped(context)
        val (root,folder,bytes,id)=sourceInfo(source)
        val o=official(id)
        val vanilla=bytes!=null&&hash(bytes).equals(o.sha1,true)
        val refs=linkedMapOf<String,Reference>()
        var skipped=0
        fun add(ref:Reference?){
            if(ref==null){skipped++;return}
            val previous=refs.putIfAbsent(ref.relative,ref)
            if(previous!=null&&previous!=ref)throw IOException("Conflicting official references")
            require(refs.size<=MAX_REFS){"Too many official files"}
        }
        if(vanilla){
            val client=o.metadata.downloads.getValue("client")
            add(reference("versions/$folder/$folder.jar",client.url,client.sha1,client.size.toLong(),Kind.CLIENT))
        }else skipped++
        o.metadata.libraries?.forEach { lib ->
            if(lib==null||lib.name.isNullOrBlank()||!Tools.checkRules(lib.rules)||Tools.isDesktopNativeLibrary(lib.name)||
                listOf("org.lwjgl","net.java.dev.jna:jna:","com.github.oshi:oshi-core:","org.ow2.asm:asm-all:").any{lib.name.startsWith(it)}){skipped++;return@forEach}
            val artifact=lib.downloads?.artifact
            if(artifact==null||artifact.path.isNullOrBlank()){skipped++;return@forEach}
            add(reference("libraries/${artifact.path}",artifact.url,artifact.sha1,artifact.size.toLong(),Kind.LIBRARY))
        }
        val index=o.metadata.assetIndex
        val assets=o.metadata.assets
        if(index!=null&&!assets.isNullOrBlank()){
            val ref=reference("assets/indexes/$assets.json",index.url,index.sha1,index.size,Kind.INDEX)
            add(ref)
            if(ref!=null&&ref.size<=MAX_METADATA){
                val indexBytes=fetch(ref.url,MAX_METADATA)
                require(indexBytes.size.toLong()==ref.size&&hash(indexBytes)==ref.sha1){"Asset index integrity failed"}
                val json=JsonParser.parseString(indexBytes.toString(Charsets.UTF_8)).asJsonObject
                if(json.get("virtual")?.asBoolean!=true&&json.get("map_to_resources")?.asBoolean!=true){
                    val objects=json.getAsJsonObject("objects")?:throw IOException("No asset objects")
                    objects.entrySet().forEach { entry ->
                        val obj=entry.value.asJsonObject;val sha=obj.get("hash")?.asString.orEmpty().lowercase()
                        if(!hashPattern.matches(sha)){skipped++;return@forEach}
                        val tail="${sha.take(2)}/$sha"
                        add(reference("assets/objects/$tail","https://resources.download.minecraft.net/$tail",sha,obj.get("size")?.asLong?:-1,Kind.ASSET))
                    }
                }else skipped+=json.getAsJsonObject("objects")?.size()?:1
            }
        }
        val findings=refs.values.mapIndexed { i,r ->
            if(i%128==0)progress(i,refs.size)
            Finding(r,inspect(root,r))
        }
        progress(refs.size,refs.size)
        return Report(root,o,findings,skipped,vanilla,folder)
    }

    /** A verified download replaces the original only after content validation and a recheck
     * that the target has not changed. Download failure leaves original bytes untouched. */
    internal fun restore(root:Path,ref:Reference,fetcher:(String,(InputStream)->Unit)->Unit):Boolean {
        val initial=inspect(root,ref)
        if(initial==Status.OK)return false
        require(initial==Status.MISSING||initial==Status.DAMAGED){"Target is not safe to repair"}
        val target=safeTarget(root,ref,true)
        // Never hash or replace an unexpectedly gigantic file under a cache name.
        val previous=if(initial==Status.DAMAGED){
            require(Files.size(target)<=MAX_FILE){"Existing file exceeds repair bounds"}
            Files.newInputStream(target,LinkOption.NOFOLLOW_LINKS).use(::sha1)
        } else null
        val stage=Files.createTempFile(target.parent,".prism-recovery-",".tmp")
        try{
            fetcher(ref.url){input->
                var total=0L
                Files.newOutputStream(stage,StandardOpenOption.TRUNCATE_EXISTING).use { out ->
                    val b=ByteArray(64*1024)
                    while(true){if(Thread.currentThread().isInterrupted)throw InterruptedIOException("Cancelled")
                        val n=input.read(b);if(n<0)break;total+=n;if(total>ref.size)throw IOException("Download exceeds expected size");out.write(b,0,n)}
                }
                require(total==ref.size&&Files.newInputStream(stage).use(::sha1)==ref.sha1){"Downloaded file integrity failed"}
            }
            // Also verify that the callback actually completed the requested transfer.
            require(Files.size(stage)==ref.size&&Files.newInputStream(stage).use(::sha1)==ref.sha1){"No verified download"}
            require(safeTarget(root,ref)==target)
            if(inspect(root,ref)==Status.OK)return false
            if(previous==null){
                // Fails rather than overwriting another process's newly-created file.
                Files.move(stage,target)
            }else{
                require(Files.isRegularFile(target,LinkOption.NOFOLLOW_LINKS)&&Files.size(target)<=MAX_FILE&&
                    Files.newInputStream(target,LinkOption.NOFOLLOW_LINKS).use(::sha1)==previous){"Target changed during repair"}
                Files.move(stage,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            }
            return true
        }finally{Files.deleteIfExists(stage)}
    }

    internal fun repair(context:Context,report:Report,progress:(Int,Int)->Unit={_,_->}):RepairResult{
        WorldArchives.requireGameStopped(context)
        require(File(ProfilePathHome.getGameHome()).canonicalFile.toPath()==report.root){"Game root changed"}
        var restored=0;var good=0;var failed=0;var first:String?=null
        val refs=report.repairable
        for((i,f) in refs.withIndex()){
            WorldArchives.requireGameStopped(context)
            progress(i,refs.size)
            try{
                if(restore(report.root,f.reference){url,consume->https(url,f.reference.size,consume)})restored++ else good++
            }catch(e:InterruptedIOException){throw e}catch(e:Exception){
                failed++
                if(first==null)first="${f.reference.relative}: ${e.message.orEmpty().take(200)}"
            }
        }
        progress(refs.size,refs.size)
        return RepairResult(restored,good,failed,first)
    }
    /** Fresh exact vanilla metadata, isolated game directory, defaults; no saves, mods,
     * profile options or account files copied. Existing profiles are never overwritten. */
    internal fun createClean(context:Context,source:Version):String{
        WorldArchives.requireGameStopped(context)
        val selected=sourceInfo(source)
        val o=official(selected.id)
        WorldArchives.requireGameStopped(context)
        require(File(ProfilePathHome.getGameHome()).canonicalFile.toPath()==selected.root){"Game root changed"}
        return createCleanAt(selected.root.resolve("versions"),o)
    }
    internal fun createCleanAt(root:Path,official:Official,suffix:String=UUID.randomUUID().toString().take(8)):String{
        require(root.toRealPath()==root&&!Files.isSymbolicLink(root)&&Regex("^[A-Za-z0-9]{4,16}$").matches(suffix))
        // Recheck identity rather than accepting arbitrary user-supplied JSON.
        verifyOfficial(official.id,official.sha1,official.payload)
        val name="Prism Recovery ${official.id} $suffix"
        val target=root.resolve(name)
        require(!Files.exists(target,LinkOption.NOFOLLOW_LINKS)){"Recovery instance already exists"}
        val stage=Files.createTempDirectory(root,".prism-recovery-")
        try{
            val cfg=VersionConfig.createIsolation(target.toFile()).apply{setGraphicsProfile("off")}
            val cfgDir=VersionsManager.getZalithVersionPath(stage.toFile()).toPath()
            Files.createDirectory(cfgDir)
            Files.write(cfgDir.resolve("VersionConfig.json"),Tools.GLOBAL_GSON.toJson(cfg).toByteArray(Charsets.UTF_8),StandardOpenOption.CREATE_NEW)
            Files.write(stage.resolve("$name.json"),official.payload,StandardOpenOption.CREATE_NEW)
            Files.move(stage,target)
            return name
        }finally{
            // Stage belongs exclusively to this task; no external instance is ever erased.
            if(Files.exists(stage,LinkOption.NOFOLLOW_LINKS))Files.walk(stage).use{it.sorted(Comparator.reverseOrder()).forEach{p->Files.deleteIfExists(p)}}
        }
    }
}
