package com.movtery.zalithlauncher.feature.download.platform.modrinth

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.movtery.zalithlauncher.feature.download.enums.Category
import com.movtery.zalithlauncher.feature.download.enums.Classify
import com.movtery.zalithlauncher.feature.download.enums.Platform
import com.movtery.zalithlauncher.feature.download.enums.VersionType
import com.movtery.zalithlauncher.feature.download.item.InfoItem
import com.movtery.zalithlauncher.feature.download.item.VersionItem
import net.kdt.pojavlaunch.modloaders.modpacks.api.ApiHandler
import java.io.File
import java.io.IOException
import java.net.URI
import java.time.Instant
import java.util.Date

/** Live Modrinth optimization search. Mode labels describe search criteria, not measured FPS. */
object OptimizedPackCatalog {
    enum class Mode(val query:String){ PERFORMANCE("optimized"), QUALITY("shaders") }
    data class Project(val info:InfoItem,val clientSupport:String)
    class VerifiedVersion(projectId:String,title:String,downloadCount:Long,uploadDate:Date,
        mcVersions:List<String>,fileName:String,sha1:String,fileUrl:String,
        val bytes:Long,val sha512:String,val loaders:Set<String>,val versionId:String,val game:String)
        :VersionItem(projectId,title,downloadCount,uploadDate,mcVersions,VersionType.RELEASE,fileName,sha1,fileUrl){
        fun verify(file:File){
            require(file.length()==bytes &&
                ModrinthModPackInstallHelper.digest(file,"SHA-1").equals(fileHash,true) &&
                ModrinthModPackInstallHelper.digest(file,"SHA-512").equals(sha512,true)){"Modpack archive integrity mismatch"}
        }
    }
    interface Api {
        fun objectGet(endpoint:String,query:Map<String,Any>):JsonObject?
        fun arrayGet(endpoint:String,query:Map<String,Any>):JsonArray?
    }
    fun api():Api=object:Api{
        private val handler=ApiHandler("https://api.modrinth.com/v2").apply{
            additionalHeaders["User-Agent"]="PrismMobile/Android-optimized-pack-catalog"
        }
        override fun objectGet(endpoint:String,query:Map<String,Any>)=handler.get(endpoint,HashMap(query),JsonObject::class.java)
        override fun arrayGet(endpoint:String,query:Map<String,Any>)=handler.get(endpoint,HashMap(query),JsonArray::class.java)
    }
    private val id=Regex("[A-Za-z0-9]{1,32}")
    private val supported=setOf("fabric","quilt","forge","neoforge","minecraft")
    private fun JsonObject.s(k:String)=get(k)?.takeIf{it.isJsonPrimitive&&it.asJsonPrimitive.isString}?.asString
    private fun JsonObject.strings(k:String)=get(k)?.takeIf{it.isJsonArray}?.asJsonArray?.mapNotNull{it.takeIf{e->e.isJsonPrimitive&&e.asJsonPrimitive.isString}?.asString}.orEmpty()
    private fun JsonObject.objects(k:String)=get(k)?.takeIf{it.isJsonArray}?.asJsonArray?.mapNotNull{it.takeIf{e->e.isJsonObject}?.asJsonObject}.orEmpty()
    private fun arr(values:List<String>)=JsonArray().apply{values.forEach{add(it)}}
    private fun date(value:String?)=runCatching{Date.from(Instant.parse(value))}.getOrDefault(Date(0))
    private fun number(o:JsonObject,k:String)=runCatching{o.get(k).asLong}.getOrDefault(0).coerceAtLeast(0)
    private fun safeIcon(value:String?)=value?.takeIf{runCatching{URI(it).let{u->u.scheme=="https"&&u.host=="cdn.modrinth.com"&&u.userInfo==null&&u.port==-1}}.getOrDefault(false)}
    fun gameVersions():List<String> =
        OfficialPackMinecraft.list().getAsJsonArray("versions").map{it.asJsonObject}
            .filter{it.s("type")=="release"}.mapNotNull{it.s("id")}.distinct()

    fun search(api:Api,game:String,mode:Mode):List<Project>{
        require(game.matches(Regex("[A-Za-z0-9._+-]{1,64}")))
        val facets=JsonArray().apply{
            add(arr(listOf("project_type:modpack")));add(arr(listOf("categories:optimization")))
            add(arr(listOf("versions:$game")))
        }
        val response=api.objectGet("search",mapOf("query" to mode.query,"index" to "relevance","limit" to 15,"facets" to facets.toString()))
            ?:throw IOException("Modrinth search unavailable")
        return response.objects("hits").mapNotNull{hit->
            val project=hit.s("project_id")?.takeIf{id.matches(it)}?:return@mapNotNull null
            val slug=hit.s("slug")?.takeIf{it.matches(Regex("[A-Za-z0-9_-]{1,128}"))}?:return@mapNotNull null
            val client=hit.s("client_side")?:"unknown"
            if(hit.s("project_type")!="modpack"||game !in hit.strings("versions")||client=="unsupported")return@mapNotNull null
            val title=hit.s("title")?.take(150)?.takeIf{it.isNotBlank()}?:return@mapNotNull null
            Project(InfoItem(Classify.MODPACK,Platform.MODRINTH,project,slug,
                arrayOf(hit.s("author")?.take(80).orEmpty()),title,hit.s("description")?.take(600).orEmpty(),
                number(hit,"downloads"),date(hit.s("date_created")),safeIcon(hit.s("icon_url")),listOf(Category.MODPACK_OPTIMIZATION)),client)
        }.distinctBy{it.info.projectId}
    }

    /** Exact selected game and listed stable release with an integrity-pinned .mrpack primary file. */
    fun releases(api:Api,project:Project,game:String):List<VerifiedVersion>{
        require(id.matches(project.info.projectId))
        val response=api.arrayGet("project/${project.info.projectId}/version",mapOf("game_versions" to arr(listOf(game)).toString(),"include_changelog" to false))
            ?:throw IOException("Modrinth release list unavailable")
        return response.mapNotNull{element->
            if(!element.isJsonObject)return@mapNotNull null
            val release=element.asJsonObject
            val versionId=release.s("id")?.takeIf{id.matches(it)}?:return@mapNotNull null
            val games=release.strings("game_versions")
            val loaders=release.strings("loaders").toSet()
            if(release.s("project_id")!=project.info.projectId||release.s("version_type")!="release"||
                game !in games||loaders.isEmpty()||!supported.containsAll(loaders)||
                release.s("status")?.let{it!="listed"}==true)return@mapNotNull null
            val entries=release.objects("files")
            val primary=entries.firstOrNull{runCatching{it.get("primary").asBoolean}.getOrDefault(false)}
                ?:entries.firstOrNull()?:return@mapNotNull null
            val name=primary.s("filename")?.takeIf{it.length in 8..200&&it.endsWith(".mrpack",true)&&
                it.none{c->c<' '||c in "\\/:*?\"<>|"}}?:return@mapNotNull null
            val url=primary.s("url")?.takeIf{safeUrl(it,project.info.projectId,versionId)}?:return@mapNotNull null
            val bytes=number(primary,"size")
            if(bytes !in 1..512L*1024*1024)return@mapNotNull null
            val hashes=primary.get("hashes")?.takeIf{it.isJsonObject}?.asJsonObject?:return@mapNotNull null
            val sha1=hashes.s("sha1")?.takeIf{it.matches(Regex("[a-fA-F0-9]{40}"))}?:return@mapNotNull null
            val sha512=hashes.s("sha512")?.takeIf{it.matches(Regex("[a-fA-F0-9]{128}"))}?:return@mapNotNull null
            VerifiedVersion(project.info.projectId,release.s("name")?.take(180)?:versionId,number(release,"downloads"),
                date(release.s("date_published")),games,name,sha1,url,bytes,sha512,loaders,versionId,game)
        }.sortedByDescending{it.uploadDate}.take(20)
    }
    private fun safeUrl(url:String,project:String,version:String):Boolean=runCatching{
        URI(url).let{it.scheme=="https"&&it.host=="cdn.modrinth.com"&&it.userInfo==null&&it.port==-1&&
            it.rawQuery==null&&it.rawFragment==null&&it.rawPath.startsWith("/data/$project/versions/$version/")&&
            !it.path.contains("..")&&!it.path.contains('\\')}
    }.getOrDefault(false)
}
