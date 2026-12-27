package com.movtery.zalithlauncher.feature.resource

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.movtery.zalithlauncher.feature.resource.PrismPackManager as Pack
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PrismPackManagerTest {
    @get:Rule val folder=TemporaryFolder()
    private val profile=Pack.Profile("1.21.1",Pack.Kind.RESOURCE)
    private fun zip(file:File,format:Int=34,unsafe:Boolean=false):File{
        ZipOutputStream(file.outputStream()).use{z->z.putNextEntry(ZipEntry("pack.mcmeta"));z.write("""{"pack":{"pack_format":$format,"description":"Fixture"}}""".toByteArray());z.closeEntry()
            if(unsafe){z.putNextEntry(ZipEntry("../bad"));z.write(byteArrayOf(1));z.closeEntry()}}
        return file
    }
    private fun hash(file:File,algorithm:String)=MessageDigest.getInstance(algorithm).digest(file.readBytes()).joinToString(""){"%02x".format(it.toInt()and 255)}
    private fun release(file:File,version:String,date:String,loader:String="minecraft",project:String="AbCd1234",game:String="1.21.1",url:String="https://cdn.modrinth.com/data/AbCd1234/versions/$version/demo.zip")=JsonObject().apply{
        addProperty("id",version);addProperty("project_id",project);addProperty("version_number",version);addProperty("date_published",date);addProperty("version_type","release")
        add("game_versions",JsonArray().apply{add(game)});add("loaders",JsonArray().apply{add(loader)})
        add("files",JsonArray().apply{add(JsonObject().apply{addProperty("filename",file.name);addProperty("size",file.length());addProperty("url",url);add("hashes",JsonObject().apply{addProperty("sha1",hash(file,"SHA-1"));addProperty("sha512",hash(file,"SHA-512"))})})})
    }
    private val project=Pack.Project("AbCd1234","Demo","")
    private fun projectMetadata()=JsonObject().apply{addProperty("id",project.id);addProperty("project_type","resourcepack")}
    private open inner class Stub:Pack.Api{
        override fun objectGet(endpoint:String,query:Map<String,Any>):JsonObject?=projectMetadata()
        override fun arrayGet(endpoint:String,query:Map<String,Any>):JsonArray?=JsonArray().apply{add(projectMetadata())}
        override fun post(endpoint:String,body:JsonObject):JsonObject?=null
    }
    private fun versions(r:JsonObject)=Pack.versions(object:Stub(){override fun arrayGet(endpoint:String,query:Map<String,Any>)=JsonArray().apply{add(r)}},profile,project)
    @Test fun exactRecognizedPackUpdateRetainsPreviousFileAndName(){
        val root=folder.newFolder("game");val packdir=File(root,"resourcepacks").apply{mkdirs()}
        val installed=zip(File(packdir,"original.zip"));val original=installed.readBytes();val fresh=zip(File(folder.root,"new.zip"),35)
        val sha1=hash(installed,"SHA-1")
        val base=release(installed,"Old1","2025-01-01T00:00:00Z");val next=release(fresh,"New2","2025-02-01T00:00:00Z")
        val results=Pack.check(object:Stub(){override fun post(endpoint:String,body:JsonObject):JsonObject{
            assertFalse(body.toString().contains("original.zip"));assertEquals("sha1",body.get("algorithm").asString)
            if(endpoint=="version_files/update"){assertEquals("minecraft",body.getAsJsonArray("loaders").single().asString)}
            return JsonObject().apply{add(sha1,if(endpoint=="version_files")base else next)}
        }},root,profile)
        val update=results.single();assertEquals(Pack.State.UPDATE,update.state);assertEquals(Pack.Compatibility.DECLARED,update.compatibility)
        val targetRelease=update.next!!;val result=Pack.install(root,profile,targetRelease,targetRelease.downloads.single(),update,fetch={_,stage->fresh.copyTo(stage,true)})
        assertEquals("original.zip",result.file.name);assertArrayEquals(fresh.readBytes(),result.file.readBytes());assertArrayEquals(original,result.backup!!.readBytes());assertFalse(File(packdir,"new.zip").exists())
    }
    @Test fun incompatibleEngineAndVersionAreNotReportedAsCompatible(){
        val fixture=zip(File(folder.root,"a.zip"));val r=versions(release(fixture,"V1","2025-01-01T00:00:00Z",loader="iris")).single()
        val shader=Pack.Profile("1.21.1",Pack.Kind.SHADER)
        assertEquals(Pack.Compatibility.UNKNOWN,Pack.compatibility(shader,r));assertEquals(Pack.Compatibility.INCOMPATIBLE,Pack.compatibility(shader.copy(engines=setOf("optifine")),r))
        assertEquals(Pack.Compatibility.DECLARED,Pack.compatibility(shader.copy(engines=setOf("iris")),r));assertEquals(Pack.Compatibility.INCOMPATIBLE,Pack.compatibility(shader.copy(game="1.20.1",engines=setOf("iris")),r))
    }
    @Test fun installRejectsHashMismatchUnsafeZipAndExistingFile(){
        val root=folder.newFolder("game");val bad=zip(File(folder.root,"bad.zip"),unsafe=true);val good=zip(File(folder.root,"good.zip"));val goodRelease=versions(release(good,"V1","2025-01-01T00:00:00Z")).single()
        assertTrue(runCatching{Pack.install(root,profile,goodRelease,goodRelease.downloads.single(),fetch={_,stage->bad.copyTo(stage,true)})}.isFailure)
        assertFalse(File(root,"resourcepacks/good.zip").exists())
        val badRelease=versions(release(bad,"V2","2025-02-01T00:00:00Z")).single()
        assertTrue(runCatching{Pack.install(root,profile,badRelease,badRelease.downloads.single(),fetch={_,stage->bad.copyTo(stage,true)})}.isFailure)
        assertFalse(File(root,"resourcepacks/bad.zip").exists())
        val first=Pack.install(root,profile,goodRelease,goodRelease.downloads.single(),fetch={_,stage->good.copyTo(stage,true)})
        assertTrue(first.file.exists());val bytes=first.file.readBytes()
        assertTrue(runCatching{Pack.install(root,profile,goodRelease,goodRelease.downloads.single(),fetch={_,_->fail("Must not download on collision")})}.isFailure)
        assertArrayEquals(bytes,first.file.readBytes())
        assertTrue(versions(release(good,"V3","2025-01-01T00:00:00Z",url="https://cdn.modrinth.com.evil.example/data/x.zip")).isEmpty())
    }
    @Test fun unknownAndUnpackedFilesAreNotClaimedCurrent(){
        val root=folder.newFolder("game");val dir=File(root,"resourcepacks").apply{mkdirs()}
        val pack=zip(File(dir,"unknown.zip"));val unpacked=File(dir,"directory").apply{mkdirs()};File(unpacked,"pack.mcmeta").writeText("""{"pack":{"pack_format":34}}""")
        File(dir,"not-a-zip.zip").writeText("not zip")
        val r=Pack.check(object:Stub(){override fun post(endpoint:String,body:JsonObject):JsonObject{
            assertEquals("version_files",endpoint);assertEquals(hash(pack,"SHA-1"),body.getAsJsonArray("hashes").single().asString);return JsonObject()
        }},root,profile).associateBy{it.name}
        assertEquals(Pack.State.NOT_FOUND,r[pack.name]?.state);assertEquals(Pack.State.UNKNOWN,r[unpacked.name]?.state);assertEquals(Pack.State.UNKNOWN,r["not-a-zip.zip"]?.state)
    }
    @Test fun searchUsesTypeAndGameFacetsAndRejectsMismatchedHits(){
        val results=Pack.search(object:Stub(){override fun objectGet(endpoint:String,query:Map<String,Any>):JsonObject{
            assertEquals("search",endpoint);assertTrue(query.getValue("facets").toString().contains("versions:1.21.1"));assertTrue(query.getValue("facets").toString().contains("project_type:resourcepack"))
            return JsonObject().apply{add("hits",JsonArray().apply{listOf("resourcepack","shader").forEach{kind->add(JsonObject().apply{addProperty("project_id",project.id);addProperty("title","Demo");addProperty("project_type",kind);add("versions",JsonArray().apply{add("1.21.1")})})}})}
        }},profile,"demo")
        assertEquals(listOf(project),results)
    }
}
