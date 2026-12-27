package com.movtery.zalithlauncher.feature.download.platform.modrinth

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class OptimizedPackCatalogTest {
    private val fake=object:OptimizedPackCatalog.Api {
        var query:Map<String,Any> = emptyMap()
        override fun objectGet(endpoint:String,query:Map<String,Any>):JsonObject {
            assertEquals("search",endpoint);this.query=query
            return JsonParser.parseString("""{"hits":[
                {"project_type":"modpack","project_id":"Good123","slug":"cool-pack","title":"Cool pack","description":"Optimization","versions":["1.21.1"],"client_side":"required","downloads":12},
                {"project_type":"modpack","project_id":"Server12","slug":"server","title":"Server","versions":["1.21.1"],"client_side":"unsupported"},
                {"project_type":"modpack","project_id":"Other123","slug":"older","title":"Older","versions":["1.20.1"],"client_side":"required"}
            ]}""").asJsonObject
        }
        override fun arrayGet(endpoint:String,query:Map<String,Any>):JsonArray {
            assertEquals("project/Good123/version",endpoint);this.query=query
            val h1="a".repeat(40);val h512="b".repeat(128)
            fun release(id:String,game:String,type:String,url:String)=
                """{"id":"$id","project_id":"Good123","name":"Release $id","version_type":"$type","game_versions":["$game"],"loaders":["fabric"],"status":"listed","date_published":"2026-01-01T12:00:00Z","files":[{"primary":true,"filename":"pack.mrpack","url":"$url","size":123,"hashes":{"sha1":"$h1","sha512":"$h512"}}]}"""
            return JsonParser.parseString("["+listOf(
                release("GoodVer","1.21.1","release","https://cdn.modrinth.com/data/Good123/versions/GoodVer/pack.mrpack"),
                release("Beta","1.21.1","beta","https://cdn.modrinth.com/data/Good123/versions/Beta/pack.mrpack"),
                release("Older","1.20.1","release","https://cdn.modrinth.com/data/Good123/versions/Older/pack.mrpack"),
                release("Fake","1.21.1","release","https://example.com/data/Good123/versions/Fake/pack.mrpack")
            ).joinToString(",")+"]").asJsonArray
        }
    }
    @Test fun liveSearchFacetsAndExactReleaseSelection(){
        val projects=OptimizedPackCatalog.search(fake,"1.21.1",OptimizedPackCatalog.Mode.PERFORMANCE)
        assertEquals(1,projects.size)
        assertEquals("optimized",fake.query["query"])
        assertTrue(fake.query["facets"].toString().contains("categories:optimization"))
        assertTrue(fake.query["facets"].toString().contains("versions:1.21.1"))
        OptimizedPackCatalog.search(fake,"1.21.1",OptimizedPackCatalog.Mode.QUALITY)
        assertEquals("shaders",fake.query["query"])
        val releases=OptimizedPackCatalog.releases(fake,projects.single(),"1.21.1")
        assertEquals(listOf("GoodVer"),releases.map{it.versionId})
        assertEquals("[\"1.21.1\"]",fake.query["game_versions"])
        assertEquals("fabric",releases.single().loaders.single())
        assertEquals(123L,releases.single().bytes)
    }
    @Test fun vanillaMetadataRequiresMatchingOfficialHashAndId(){
        val payload="""{"id":"1.21.1","mainClass":"net.minecraft.client.main.Main","downloads":{"client":{}}}""".toByteArray()
        val sha1=java.security.MessageDigest.getInstance("SHA-1").digest(payload).joinToString(""){"%02x".format(it)}
        OfficialPackMinecraft.verify(payload,"1.21.1",sha1)
        assertThrows(IllegalArgumentException::class.java){OfficialPackMinecraft.verify(payload,"1.21.2",sha1)}
        assertThrows(IllegalArgumentException::class.java){OfficialPackMinecraft.verify(payload,"1.21.1","0".repeat(40))}
    }
}
