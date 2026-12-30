package com.movtery.zalithlauncher.feature.mod

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import net.kdt.pojavlaunch.modloaders.modpacks.models.ModrinthIndex
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class PrismPackWorkshopTest {
    @get:Rule val folder=TemporaryFolder()
    private val profile=PrismPackWorkshop.Profile("1.21.1","Fabric","0.16.0")
    private fun jar(dir:File,name:String,id:String,dependency:String?=null):File {
        val file=File(dir,name)
        val meta=JsonObject().apply{addProperty("id",id);addProperty("version","1.0");dependency?.let{add("depends",JsonObject().apply{addProperty(it,"*")})}}
        ZipOutputStream(file.outputStream()).use{zip->zip.putNextEntry(ZipEntry("fabric.mod.json"));zip.write(meta.toString().toByteArray());zip.closeEntry()}
        return file
    }
    private fun response(f:PrismPackWorkshop.Fingerprint,url:String="https://cdn.modrinth.com/data/ABCDEF12/versions/VER12345/mod.jar",sha1:String=f.sha1,size:Long=f.size):JsonObject =
        JsonObject().apply{add(f.sha512,JsonObject().apply{
            addProperty("id","VER12345");addProperty("project_id","ABCDEF12")
            add("game_versions",JsonArray().apply{add("1.21.1")});add("loaders",JsonArray().apply{add("fabric")})
            add("files",JsonArray().apply{add(JsonObject().apply{
                addProperty("size",size);addProperty("url",url)
                add("hashes",JsonObject().apply{addProperty("sha1",sha1);addProperty("sha512",f.sha512)})
            })})
        })}
    private fun reason(expected:PrismPackWorkshop.Reason,task:()->Unit){
        try{task();fail("Expected "+expected.name)}catch(e:PrismPackWorkshop.Blocked){assertEquals(expected,e.reason)}
    }
    @Test fun exactBothHashesBuildStandardMetadataOnlyArchive(){
        val dir=folder.newFolder("mods");val pins=folder.newFile("lock-placeholder").also{it.delete()}
        val active=jar(dir,"demo.jar","demo")
        jar(dir,"disabled.jar.disabled","disabled")
        val hash=PrismPackWorkshop.fingerprint(dir,active)
        val pack=PrismPackWorkshop.prepare(dir,profile,pins,"Demo pack","1.2.3"){endpoint,body->
            assertEquals("version_files",endpoint);assertEquals("sha512",body.get("algorithm").asString)
            assertEquals(listOf(hash.sha512),body.getAsJsonArray("hashes").map{it.asString})
            assertFalse(body.toString().contains("demo.jar"))
            response(hash)
        }
        assertEquals(1,pack.count);assertEquals(1,pack.excludedDisabled)
        ZipInputStream(ByteArrayInputStream(pack.bytes)).use{zip->
            assertEquals("modrinth.index.json",zip.nextEntry.name)
            val index=Gson().fromJson(String(zip.readBytes(),Charsets.UTF_8),ModrinthIndex::class.java)
            assertEquals(1,index.formatVersion);assertEquals("minecraft",index.game);assertEquals("Demo pack",index.name)
            assertEquals("1.2.3",index.versionId);assertEquals("1.21.1",index.dependencies["minecraft"]);assertEquals("0.16.0",index.dependencies["fabric-loader"])
            val f=index.files.single()
            assertEquals("mods/demo.jar",f.path);assertEquals(hash.sha1,f.hashes.sha1);assertEquals(hash.sha512,f.hashes.sha512)
            assertEquals(hash.size,f.fileSize.toLong());assertEquals("required",f.env!!.client);assertEquals("unsupported",f.env!!.server)
            assertEquals("https://cdn.modrinth.com/data/ABCDEF12/versions/VER12345/mod.jar",f.downloads.single())
            assertNull(zip.nextEntry)
        }
        assertTrue(active.isFile)
    }
    @Test fun rejectsUnknownWrongHashLengthAndUnsafeUri(){
        val dir=folder.newFolder("mods");val pins=File(folder.root,"pins.json")
        val f=PrismPackWorkshop.fingerprint(dir,jar(dir,"demo.jar","demo"))
        listOf(JsonObject(),response(f,sha1="0".repeat(40)),response(f,size=f.size+1),
            response(f,url="https://cdn.modrinth.com.evil.example/data/ABCDEF12/versions/VER12345/mod.jar"),
            response(f,url="https://cdn.modrinth.com/data/ABCDEF12/versions/VER12345/%2e%2e/x.jar")).forEach { remote->
            reason(PrismPackWorkshop.Reason.UNRECOGNIZED){PrismPackWorkshop.prepare(dir,profile,pins,"Demo","v1"){_,_->remote}}
        }
        reason(PrismPackWorkshop.Reason.NETWORK){PrismPackWorkshop.prepare(dir,profile,pins,"Demo","v1"){_,_->null}}
    }
    @Test fun pinsPersistAcrossDisableAndBlockChangedContentWithoutNetwork(){
        val dir=folder.newFolder("mods");val pins=File(folder.root,"pins.json")
        val f=jar(dir,"demo.jar","demo")
        val hash=PrismPackWorkshop.fingerprint(dir,f).sha512
        PrismPackWorkshop.setPin(pins,f.name,hash)
        assertEquals(hash,PrismPackWorkshop.readPins(pins)["demo.jar"])
        val disabled=PrismModAudit.setEnabled(dir,f,false)
        assertEquals(PrismPackWorkshop.PinState.PINNED,PrismPackWorkshop.scan(dir,"fabric",pins).entries.single().pin)
        val back=PrismModAudit.setEnabled(dir,disabled,true)
        val locked=PrismModUpdates.check(dir,"1.21.1","fabric",PrismPackWorkshop.readPins(pins)){_,_->throw AssertionError("Pinned mod should not request metadata")}
        assertEquals(PrismModUpdates.State.LOCKED,locked.single().state)
        back.appendText("changed")
        assertEquals(PrismPackWorkshop.PinState.CHANGED,PrismPackWorkshop.scan(dir,"fabric",pins).entries.single().pin)
        reason(PrismPackWorkshop.Reason.LOCK_CHANGED){PrismPackWorkshop.prepare(dir,profile,pins,"Demo","v1"){_,_->throw AssertionError("No API request allowed")}}
        PrismPackWorkshop.setPin(pins,"demo.jar",null);assertTrue(PrismPackWorkshop.readPins(pins).isEmpty())
    }
    @Test fun dependencyMapDistinguishesDisabledAndMissingAndBlocksExport(){
        val dir=folder.newFolder("mods");val pins=File(folder.root,"pins")
        jar(dir,"a.jar","a","b");jar(dir,"b.jar.disabled","b","unknown")
        val scan=PrismPackWorkshop.scan(dir,"fabric",pins)
        assertEquals(PrismPackWorkshop.DependencyState.DISABLED,scan.entries[0].dependencies.single().state)
        assertEquals(PrismPackWorkshop.DependencyState.MISSING,scan.entries[1].dependencies.single().state)
        reason(PrismPackWorkshop.Reason.DEPENDENCIES){PrismPackWorkshop.prepare(dir,profile,pins,"Demo","v1"){_,_->throw AssertionError("Must not query")}}
    }
    @Test fun rejectsFileMutationDuringLookupAndUnsupportedModFiles(){
        val dir=folder.newFolder("mods");val pins=File(folder.root,"pins")
        val jar=jar(dir,"a.jar","a")
        val hash=PrismPackWorkshop.fingerprint(dir,jar)
        reason(PrismPackWorkshop.Reason.MOD_CHANGED){PrismPackWorkshop.prepare(dir,profile,pins,"Demo","v1"){_,_->jar.appendText("changed");response(hash)}}
        File(dir,"legacy.zip").writeText("not a JAR")
        reason(PrismPackWorkshop.Reason.INCOMPLETE){PrismPackWorkshop.prepare(dir,profile,pins,"Demo","v1"){_,_->throw AssertionError("Must not query")}}
    }
}
