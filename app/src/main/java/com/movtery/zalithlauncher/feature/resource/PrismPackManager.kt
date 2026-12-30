package com.movtery.zalithlauncher.feature.resource

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.movtery.zalithlauncher.feature.mod.PrismModAudit
import com.movtery.zalithlauncher.utils.path.UrlManager
import net.kdt.pojavlaunch.modloaders.modpacks.api.ApiHandler
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.URL
import java.nio.file.Files
import java.security.MessageDigest
import java.time.Instant
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipFile

/** Per-instance resource/shader pack catalog. Metadata before any write, exact hashes before replacing files. */
object PrismPackManager {
    enum class Kind(val directory:String,val projectType:String) { RESOURCE("resourcepacks","resourcepack"), SHADER("shaderpacks","shader") }
    enum class Compatibility { DECLARED, INCOMPATIBLE, UNKNOWN }
    enum class State { UPDATE, CURRENT, NO_NEWER, INCOMPATIBLE, UNKNOWN, NOT_FOUND, ERROR }
    data class Profile(val game:String?,val kind:Kind,val engines:Set<String> = emptySet()) {
        fun loaders():Set<String> = if(kind==Kind.RESOURCE)setOf("minecraft") else engines.intersect(setOf("iris","optifine","canvas"))
    }
    data class Local(val name:String,val size:Long?,val metadata:String?,val valid:Boolean,val folder:Boolean)
    data class Project(val id:String,val title:String,val description:String)
    data class Download(val name:String,val url:String,val size:Long,val sha512:String,val sha1:String)
    data class Release(val id:String,val projectId:String,val title:String,val gameVersions:Set<String>,val loaders:Set<String>,
                       val date:Instant?,val type:String?,val dependencies:Int,val downloads:List<Download>)
    data class Update(val name:String,val state:State,val compatibility:Compatibility,val installed:String?=null,
                      val next:Release?=null,val oldHash:String?=null,val oldSha512:String?=null)
    data class Installed(val file:File,val backup:File?)
    interface Api {
        fun objectGet(endpoint:String,query:Map<String,Any> = emptyMap()):JsonObject?
        fun arrayGet(endpoint:String,query:Map<String,Any> = emptyMap()):JsonArray?
        fun post(endpoint:String,body:JsonObject):JsonObject?
    }
    fun api():Api = object:Api {
        private val handler=ApiHandler("https://api.modrinth.com/v2").apply{additionalHeaders["User-Agent"]="PrismMobile/Android-resource-manager"}
        override fun objectGet(endpoint:String,query:Map<String,Any>):JsonObject?=if(query.isEmpty())handler.get(endpoint,JsonObject::class.java)else handler.get(endpoint,HashMap(query),JsonObject::class.java)
        override fun arrayGet(endpoint:String,query:Map<String,Any>):JsonArray?=if(query.isEmpty())handler.get(endpoint,JsonArray::class.java)else handler.get(endpoint,HashMap(query),JsonArray::class.java)
        override fun post(endpoint:String,body:JsonObject):JsonObject?=handler.post(endpoint,body,JsonObject::class.java)
    }
    private const val MAX_BYTES=512L*1024*1024
    private val idPattern=Regex("[A-Za-z0-9]{1,32}")
    private val hex1=Regex("[0-9a-f]{40}")
    private val hex512=Regex("[0-9a-f]{128}")
    private fun JsonObject.string(key:String)=get(key)?.takeIf{it.isJsonPrimitive&&it.asJsonPrimitive.isString}?.asString
    private fun JsonObject.obj(key:String)=get(key)?.takeIf{it.isJsonObject}?.asJsonObject
    private fun JsonObject.objects(key:String)=get(key)?.takeIf{it.isJsonArray}?.asJsonArray?.mapNotNull{it.takeIf{e->e.isJsonObject}?.asJsonObject}.orEmpty()
    private fun JsonObject.strings(key:String)=get(key)?.takeIf{it.isJsonArray}?.asJsonArray?.mapNotNull{it.takeIf{e->e.isJsonPrimitive&&e.asJsonPrimitive.isString}?.asString}?.toSet().orEmpty()
    private fun arr(values:Iterable<String>)=JsonArray().apply{values.forEach{add(it)}}
    private fun active(){if(Thread.currentThread().isInterrupted)throw InterruptedException()}
    private fun child(parent:File,name:String,create:Boolean=false):File {
        if(!parent.isDirectory||Files.isSymbolicLink(parent.toPath()))throw IOException("Unsafe instance folder")
        val dir=File(parent,name)
        if(Files.isSymbolicLink(dir.toPath())||dir.canonicalFile!=File(parent.canonicalFile,name))throw IOException("Unsafe pack folder")
        if(create&&!dir.exists()&&!dir.mkdir())throw IOException("Cannot create pack folder")
        if(dir.exists()&&!dir.isDirectory)throw IOException("Invalid pack folder")
        return dir
    }
    private fun safeName(name:String)=name.length in 5..200&&name.endsWith(".zip",true)&&name.trim()==name&&
        name.none{it<' '||it=='\u007f'||it in "\\/:*?\"<>|"}&&!name.startsWith('.')
    private fun safeUrl(url:String,project:String,id:String):Boolean=runCatching{URI(url).let{it.scheme=="https"&&it.host=="cdn.modrinth.com"&&it.port==-1&&it.userInfo==null&&it.rawQuery==null&&it.rawFragment==null&&it.rawPath.startsWith("/data/$project/versions/$id/")&&it.rawPath.substringAfter("/data/$project/versions/$id/").isNotBlank()&&!it.path.contains("..")&&!it.path.contains('\\')}}.getOrDefault(false)
    private fun regular(file:File)=Files.isRegularFile(file.toPath())&&!Files.isSymbolicLink(file.toPath())
    private fun markedPack(meta:String?)=meta!=null
    private fun readMetadata(input:InputStream):String?=input.use{
        val out=java.io.ByteArrayOutputStream(); val chunk=ByteArray(4096)
        while(out.size()<=65536){val n=it.read(chunk);if(n<0)break;out.write(chunk,0,n)}
        val bytes=out.toByteArray()
        if(bytes.size>65536)return null
        val pack=JsonParser.parseString(bytes.toString(Charsets.UTF_8)).takeIf{e->e.isJsonObject}?.asJsonObject?.obj("pack")?:return null
        val format=pack.get("pack_format")?:pack.get("min_format")?:pack.get("supported_formats")
        val max=pack.get("max_format")
        format?.toString()?.take(100)?.let{if(max!=null)"$it–${max.toString().take(100)}" else it}?:"?"
    }
    private fun inspect(file:File,kind:Kind):Local {
        val isDir=file.isDirectory
        val marker=runCatching{
            if(isDir){
                if(kind==Kind.SHADER)child(file,"shaders").takeIf{it.isDirectory}?.let{"shaders/"}
                else File(file,"pack.mcmeta").takeIf{regular(it)}?.inputStream()?.let(::readMetadata)
            }else ZipFile(file).use{archive->
                if(archive.size()>100000)return@use null
                if(kind==Kind.RESOURCE)archive.getEntry("pack.mcmeta")?.takeIf{!it.isDirectory&&it.size in 1..65536}?.let{readMetadata(archive.getInputStream(it))}
                else archive.entries().asSequence().firstOrNull{!it.isDirectory&&it.name.startsWith("shaders/")}?.let{"shaders/"}
            }
        }.getOrNull()
        return Local(file.name,if(isDir)null else file.length(),marker,markedPack(marker),isDir)
    }
    fun list(root:File,kind:Kind):List<Local>{
        val dir=child(root,kind.directory)
        return dir.listFiles()?.asSequence()?.filter{!Files.isSymbolicLink(it.toPath())&&(it.isDirectory||regular(it)&&safeName(it.name))&&!it.name.startsWith('.')}
            ?.sortedBy{it.name.lowercase(Locale.ROOT)}?.take(200)?.map{active();inspect(it,kind)}?.toList().orEmpty()
    }
    /** Shader loader metadata from actual enabled mod IDs (or installed OptiFine version metadata), not file names. */
    fun engines(root:File,components:List<String>):Set<String>{
        val result=mutableSetOf<String>()
        if(components.any{it.equals("optifine",true)})result.add("optifine")
        val base=components.firstOrNull{it.lowercase(Locale.ROOT) in setOf("fabric","quilt","forge","neoforge")}
        val mods=child(root,"mods")
        if(mods.isDirectory)PrismModAudit.scan(mods,base).jars.filter{it.enabled}.forEach{jar->
            val ids=jar.mods.flatMap{listOf(it.id)+it.provides}+jar.embeddedIds
            result.addAll(ids.filter{it in setOf("iris","optifine","canvas")})
        }
        return result
    }
    fun compatibility(profile:Profile,version:Release):Compatibility{
        val game=profile.game?:return Compatibility.UNKNOWN
        if(game !in version.gameVersions)return if(version.gameVersions.isEmpty())Compatibility.UNKNOWN else Compatibility.INCOMPATIBLE
        val loaders=profile.loaders()
        if(loaders.isEmpty()||version.loaders.isEmpty())return Compatibility.UNKNOWN
        return if(version.loaders.any{it in loaders})Compatibility.DECLARED else Compatibility.INCOMPATIBLE
    }
    fun search(api:Api,profile:Profile,query:String):List<Project>{
        val game=profile.game?:throw IOException("Unknown Minecraft version")
        val facets=JsonArray().apply{add(arr(listOf("project_type:${profile.kind.projectType}")));add(arr(listOf("versions:$game")))}
        val response=api.objectGet("search", mapOf("query" to query.take(100),"facets" to facets.toString(),"limit" to 30,"index" to if(query.isBlank())"downloads" else "relevance"))?:throw IOException("Catalog unavailable")
        return response.objects("hits").take(30).mapNotNull{hit->
            val id=hit.string("project_id")?.takeIf(idPattern::matches)?:return@mapNotNull null
            if(hit.string("project_type")!=profile.kind.projectType||game !in hit.strings("versions"))return@mapNotNull null
            Project(id,hit.string("title")?.take(160)?:id,hit.string("description")?.take(350).orEmpty())
        }
    }
    private fun release(raw:JsonObject):Release?{
        val id=raw.string("id")?.takeIf(idPattern::matches)?:return null
        val project=raw.string("project_id")?.takeIf(idPattern::matches)?:return null
        val files=raw.objects("files").mapNotNull{f->
            val name=f.string("filename")?.takeIf(::safeName)?:return@mapNotNull null
            val url=f.string("url")?.takeIf{safeUrl(it,project,id)}?:return@mapNotNull null
            val sha512=f.obj("hashes")?.string("sha512")?.lowercase(Locale.ROOT)?.takeIf(hex512::matches)?:return@mapNotNull null
            val sha1=f.obj("hashes")?.string("sha1")?.lowercase(Locale.ROOT)?.takeIf(hex1::matches)?:return@mapNotNull null
            val size=runCatching{f.get("size")?.asLong}.getOrNull()?.takeIf{it in 1..MAX_BYTES}?:return@mapNotNull null
            Download(name,url,size,sha512,sha1)
        }.distinct()
        return Release(id,project,(raw.string("version_number")?:raw.string("name")?:id).take(160),raw.strings("game_versions"),raw.strings("loaders"),
            runCatching{Instant.parse(raw.string("date_published"))}.getOrNull(),raw.string("version_type"),raw.objects("dependencies").count{it.string("dependency_type")=="required"},files)
    }
    fun versions(api:Api,profile:Profile,project:Project):List<Release>{
        require(idPattern.matches(project.id))
        val game=profile.game?:throw IOException("Unknown Minecraft version")
        val metadata=api.objectGet("project/${project.id}")?:throw IOException("Project metadata unavailable")
        if(metadata.string("id")!=project.id||metadata.string("project_type")!=profile.kind.projectType)throw IOException("Unexpected project type")
        val raw=api.arrayGet("project/${project.id}/version", mapOf("game_versions" to arr(listOf(game)).toString(),"include_changelog" to false))?:throw IOException("Versions unavailable")
        return raw.mapNotNull{it.takeIf{e->e.isJsonObject}?.asJsonObject?.let(::release)}.filter{it.projectId==project.id&&game in it.gameVersions&&it.downloads.isNotEmpty()}
            .sortedWith(compareByDescending<Release>{compatibility(profile,it)==Compatibility.DECLARED}.thenByDescending{it.date}).take(50)
    }
    private fun hash(file:File,algorithm:String):String{
        if(!regular(file)||file.length() !in 1..MAX_BYTES)throw IOException("Invalid archive")
        val len=file.length();val modified=file.lastModified();val digest=MessageDigest.getInstance(algorithm)
        var total=0L
        file.inputStream().buffered().use{input->val bytes=ByteArray(65536);while(true){active();val n=input.read(bytes);if(n<0)break;total+=n;if(total>len)throw IOException("Archive changed");digest.update(bytes,0,n)}}
        if(total!=len||len!=file.length()||modified!=file.lastModified()||!regular(file))throw IOException("Archive changed")
        return digest.digest().joinToString(""){"%02x".format(Locale.ROOT,it.toInt()and 255)}
    }
    fun check(api:Api,root:File,profile:Profile):List<Update>{
        val files=list(root,profile.kind);val dir=child(root,profile.kind.directory)
        val results=mutableListOf<Update>();val hashes=mutableListOf<Pair<String,String>>()
        var budget=2L*1024*1024*1024
        files.forEach{local->
            active();val size=local.size
            val h=if(local.valid&&size!=null&&size in 1..minOf(MAX_BYTES,budget)){budget-=size;runCatching{hash(File(dir,local.name),"SHA-1")}.getOrNull()}else null
            if(h==null)results.add(Update(local.name,State.UNKNOWN,Compatibility.UNKNOWN))else hashes.add(local.name to h)
        }
        hashes.chunked(30).forEach{batch->
            active();val current=runCatching{api.post("version_files",JsonObject().apply{add("hashes",arr(batch.map{it.second}.distinct()));addProperty("algorithm","sha1")})}.getOrNull()
            if(current==null){results.addAll(batch.map{Update(it.first,State.ERROR,Compatibility.UNKNOWN)});return@forEach}
            val verified=mutableMapOf<String,String>()
            val candidates=batch.filter{(name,h)->
                active();val local=File(dir,name)
                val remote=current.obj(h)?.let(::release)?.downloads?.filter{f->f.sha1==h&&f.size==local.length()}.orEmpty()
                if(remote.isEmpty())false else {
                    val sha512=runCatching{hash(local,"SHA-512")}.getOrNull()
                    if(sha512!=null&&remote.any{it.sha512==sha512}){verified[name]=sha512;true}else false
                }
            }
            results.addAll((batch-candidates.toSet()).map{Update(it.first,if(current.has(it.second))State.UNKNOWN else State.NOT_FOUND,Compatibility.UNKNOWN)})
            if(candidates.isEmpty())return@forEach
            val projects=candidates.mapNotNull{current.obj(it.second)?.string("project_id")?.takeIf(idPattern::matches)}.distinct()
            val types=runCatching{api.arrayGet("projects",mapOf("ids" to arr(projects).toString()))}.getOrNull()?.mapNotNull{it.takeIf{e->e.isJsonObject}?.asJsonObject}?.associate{it.string("id") to it.string("project_type")}
            val loaders=profile.loaders();val game=profile.game
            val updates=if(game==null||loaders.isEmpty())null else runCatching{api.post("version_files/update",JsonObject().apply{add("hashes",arr(candidates.map{it.second}.distinct()));addProperty("algorithm","sha1");add("game_versions",arr(listOf(game)));add("loaders",arr(loaders));add("version_types",arr(listOf("release")))})}.getOrNull()
            candidates.forEach{(name,h)->
                val installed=release(current.obj(h)!!)!!
                val c=if(types?.get(installed.projectId)==profile.kind.projectType)compatibility(profile,installed)else Compatibility.UNKNOWN
                val next=updates?.obj(h)?.let(::release)
                val state=when{
                    types==null->State.ERROR
                    types[installed.projectId]!=profile.kind.projectType->State.UNKNOWN
                    game==null||loaders.isEmpty()->State.UNKNOWN
                    updates==null->State.ERROR
                    next==null->State.INCOMPATIBLE
                    next.projectId!=installed.projectId||compatibility(profile,next)!=Compatibility.DECLARED||next.type!="release"||next.downloads.isEmpty()->State.UNKNOWN
                    next.id==installed.id||next.downloads.any{it.sha1==h}->State.CURRENT
                    next.date==null||installed.date==null->State.UNKNOWN
                    !next.date.isAfter(installed.date)->State.NO_NEWER
                    else->State.UPDATE
                }
                results.add(Update(name,state,c,installed.title,if(state==State.UPDATE)next else null,h,verified[name]))
            }
        }
        return results.sortedBy{it.name.lowercase(Locale.ROOT)}
    }
    private fun transfer(download:Download,target:File){
        val connection=UrlManager.createHttpConnection(URL(download.url)).apply{instanceFollowRedirects=false;readTimeout=20000}
        try{
            if(connection.responseCode!=200)throw IOException("CDN HTTP ${connection.responseCode}")
            val expected=connection.contentLengthLong
            if(expected>=0&&expected!=download.size)throw IOException("Unexpected CDN length")
            connection.inputStream.use{input->target.outputStream().use{output->
                val bytes=ByteArray(65536);var total=0L
                while(true){active();val count=input.read(bytes);if(count<0)break;total+=count;if(total>download.size)throw IOException("Exceeded declared length");output.write(bytes,0,count)}
                if(total!=download.size)throw IOException("Incomplete download")
            }}
        }finally{connection.disconnect()}
    }
    /** Original pack retained in a separate backup folder. Keep its file name so options.txt references do not drift. */
    fun install(root:File,profile:Profile,release:Release,download:Download,old:Update?=null,
                idle:()->Boolean={true},fetch:(Download,File)->Unit=::transfer):Installed {
        require(download in release.downloads&&safeName(download.name)&&safeUrl(download.url,release.projectId,release.id)&&hex1.matches(download.sha1)&&hex512.matches(download.sha512)&&download.size in 1..MAX_BYTES)
        require(profile.game!=null&&profile.game in release.gameVersions&&compatibility(profile,release)!=Compatibility.INCOMPATIBLE)
        if(old!=null)require(old.state==State.UPDATE&&old.next==release&&old.oldHash!=null&&old.oldSha512!=null&&safeName(old.name)&&compatibility(profile,release)==Compatibility.DECLARED)
        if(!idle())throw IOException("Game or task active")
        val dir=child(root,profile.kind.directory,true);val target=File(dir,old?.name?:download.name)
        if(old==null&&Files.exists(target.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS))throw IOException("Pack file already exists")
        if(old!=null&&(!regular(target)||(hash(target,"SHA-1")!=old.oldHash||hash(target,"SHA-512")!=old.oldSha512)))throw IOException("Installed pack changed; recheck first")
        if(dir.usableSpace<download.size)throw IOException("Not enough storage")
        val stage=File.createTempFile(".prism-pack-",".part",dir)
        var backup:File?=null
        try{
            fetch(download,stage);active()
            if(stage.length()!=download.size||hash(stage,"SHA-512")!=download.sha512||hash(stage,"SHA-1")!=download.sha1||!inspect(stage,profile.kind).valid)throw IOException("Archive failed verification")
            if(!idle())throw IOException("Game or task active")
            // Reject suspicious names in the ZIP even though the archive is never extracted by the launcher.
            ZipFile(stage).use{zip->if(zip.size()>100000||zip.entries().asSequence().any{e->e.name.startsWith('/')||e.name.contains('\\')||e.name.split('/').contains("..")||e.name.contains(':')})throw IOException("Unsafe archive path")}
            if(old!=null){
                if(!regular(target)||(hash(target,"SHA-1")!=old.oldHash||hash(target,"SHA-512")!=old.oldSha512))throw IOException("Installed pack changed; recheck first")
                val backups=child(child(root,".prism-pack-backups",true),profile.kind.directory,true)
                val folder=child(backups,UUID.randomUUID().toString(),true)
                backup=File(folder,target.name)
                Files.move(target.toPath(),backup.toPath())
            }
            try{Files.move(stage.toPath(),target.toPath())}
            catch(error:Exception){
                backup?.let{if(!Files.exists(target.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS))runCatching{Files.move(it.toPath(),target.toPath())}}
                throw error
            }
            return Installed(target,backup)
        }finally{stage.delete()}
    }
}
