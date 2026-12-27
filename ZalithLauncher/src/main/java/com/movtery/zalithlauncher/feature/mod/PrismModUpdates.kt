package com.movtery.zalithlauncher.feature.mod

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import net.kdt.pojavlaunch.modloaders.modpacks.api.ApiHandler
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.util.Locale

/** Exact content-hash lookups using the existing Modrinth API transport. No JAR contents are uploaded. */
object PrismModUpdates {
    enum class State { UPDATE, CURRENT, NO_NEWER_RELEASE, NOT_FOUND, NOT_COMPATIBLE, UNKNOWN, NETWORK_ERROR, LOCKED, LOCK_CHANGED }
    data class Result(val file:String,val state:State,val installed:String?=null,val available:String?=null,
                      val projectId:String?=null,val versionId:String?=null)
    private val knownLoaders=setOf("fabric","quilt","forge","neoforge")
    private val safeId=Regex("[A-Za-z0-9]{1,32}")
    private fun JsonObject.str(name:String):String?=get(name)?.takeIf{it.isJsonPrimitive&&it.asJsonPrimitive.isString}?.asString
    private fun JsonObject.obj(name:String):JsonObject?=get(name)?.takeIf{it.isJsonObject}?.asJsonObject
    private fun JsonObject.strings(name:String):List<String> = get(name)?.takeIf{it.isJsonArray}?.asJsonArray
        ?.mapNotNull{it.takeIf{e->e.isJsonPrimitive&&e.asJsonPrimitive.isString}?.asString}.orEmpty()
    private fun array(values:List<String>)=JsonArray().apply{values.forEach{add(it)}}
    private fun matchingHash(v:JsonObject,hash:String)=v.get("files")?.takeIf{it.isJsonArray}?.asJsonArray
        ?.any{it.takeIf{e->e.isJsonObject}?.asJsonObject?.obj("hashes")?.str("sha1")?.equals(hash,true)==true}==true

    fun check(directory:File,game:String?,loader:String?,pins:Map<String,String> = emptyMap(),post:(String,JsonObject)->JsonObject? = {endpoint,body->
        ApiHandler("https://api.modrinth.com/v2").post(endpoint,body,JsonObject::class.java)
    }):List<Result>{
        val files=PrismModAudit.list(directory)
        val normalized=loader?.lowercase(Locale.ROOT)
        if(game.isNullOrBlank()||normalized==null||normalized !in knownLoaders)return files.map{Result(it.name,State.UNKNOWN)}
        val results=mutableListOf<Result>()
        // Limit requests/session and total hashing, with explicit unknown statuses for skipped files.
        val hashes=mutableListOf<Pair<File,String>>()
        var budget=2L*1024*1024*1024
        files.forEachIndexed{i,file->
            if(Thread.currentThread().isInterrupted)throw InterruptedException()
            val pinned = pins[PrismPackWorkshop.baseName(file.name)]
            if(pinned!=null){
                val actual = if(i<1000&&file.length() in 1..budget){budget-=file.length();runCatching{PrismPackWorkshop.fingerprint(directory,file).sha512}.getOrNull()}else null
                results.add(Result(file.name,if(actual==pinned)State.LOCKED else State.LOCK_CHANGED))
                return@forEachIndexed
            }
            if(i>=1000||file.length()>budget){results.add(Result(file.name,State.UNKNOWN));return@forEachIndexed}
            budget-=file.length()
            val hash=runCatching{sha1(file)}.getOrNull()
            if(hash==null)results.add(Result(file.name,State.UNKNOWN))else hashes.add(file to hash)
        }
        hashes.chunked(80).forEach{batch->
            if(Thread.currentThread().isInterrupted)throw InterruptedException()
            val body=JsonObject().apply{add("hashes",array(batch.map{it.second}.distinct()));addProperty("algorithm","sha1")}
            val current=runCatching{post("version_files",body)}.getOrNull()
            if(current==null){results.addAll(batch.map{Result(it.first.name,State.NETWORK_ERROR)});return@forEach}
            val recognized=batch.filter{(_,hash)->current.obj(hash)?.let{matchingHash(it,hash)&&it.str("id")!=null&&it.str("project_id")!=null}==true}
            results.addAll((batch-recognized.toSet()).map{(file,hash)->Result(file.name,if(current.has(hash))State.UNKNOWN else State.NOT_FOUND)})
            if(recognized.isEmpty())return@forEach
            val lookup=JsonObject().apply{
                add("hashes",array(recognized.map{it.second}.distinct()))
                addProperty("algorithm","sha1")
                add("game_versions",array(listOf(game)))
                add("loaders",array(listOf(normalized)))
                add("version_types",array(listOf("release")))
            }
            val updates=runCatching{post("version_files/update",lookup)}.getOrNull()
            recognized.forEach{(file,hash)->
                val installed=current.obj(hash)!!
                results.add(if(updates==null)Result(file.name,State.NETWORK_ERROR,installed.str("version_number"))
                else evaluate(file.name,hash,game,normalized,installed,updates.obj(hash)))
            }
        }
        return results.sortedBy{it.file.lowercase(Locale.ROOT)}
    }
    private fun evaluate(file:String,hash:String,game:String,loader:String,current:JsonObject,next:JsonObject?):Result{
        val installed=current.str("version_number")
        if(next==null)return Result(file,State.NOT_COMPATIBLE,installed)
        val version=next.str("version_number")
        val id=next.str("id")?.takeIf(safeId::matches)
        val project=next.str("project_id")?.takeIf(safeId::matches)
        if(id==null||project==null||project!=current.str("project_id")||version.isNullOrBlank()
            ||game !in next.strings("game_versions")||loader !in next.strings("loaders")||next.str("version_type")!="release")
            return Result(file,State.UNKNOWN,installed)
        if(id==current.str("id")||matchingHash(next,hash))return Result(file,State.CURRENT,installed)
        val before=runCatching{Instant.parse(current.str("date_published"))}.getOrNull()
        val after=runCatching{Instant.parse(next.str("date_published"))}.getOrNull()
        // Never label a different but older release as an upgrade. Date, not arbitrary name ordering.
        if(before==null||after==null)return Result(file,State.UNKNOWN,installed,version)
        if(!after.isAfter(before))return Result(file,State.NO_NEWER_RELEASE,installed,version)
        return Result(file,State.UPDATE,installed,version,project,id)
    }
    private fun sha1(file:File):String{
        val length=file.length();val modified=file.lastModified()
        val md=MessageDigest.getInstance("SHA-1")
        file.inputStream().buffered().use{input->
            val buffer=ByteArray(64*1024)
            while(true){if(Thread.currentThread().isInterrupted)throw InterruptedException();val n=input.read(buffer);if(n<0)break;md.update(buffer,0,n)}
        }
        if(file.length()!=length||file.lastModified()!=modified)throw IOException("File changed during scan")
        return md.digest().joinToString(""){String.format(Locale.ROOT,"%02x",it.toInt()and 255)}
    }
}
