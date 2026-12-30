package com.movtery.zalithlauncher.feature.download.platform.curseforge

import android.app.Application
import com.google.gson.JsonParser
import net.kdt.pojavlaunch.modloaders.modpacks.api.ApiHandler
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CurseForgeRequestFlowTest {
    @Test fun missingKeyStopsBeforeNetwork() {
        val api = CurseForgeApi { null }
        val e = assertThrows(CurseForgeApi.ApiException::class.java) {
            api.get("mods/search", com.google.gson.JsonObject::class.java)
        }
        assertEquals(CurseForgeApi.Failure.MISSING, e.failure)
    }

    private class FakeApi(private val responses: Map<String, String>) : ApiHandler(CurseForgeApi.BASE) {
        val requested = mutableListOf<String>()
        override fun <T> get(endpoint: String, tClass: Class<T>): T? {
            requested.add(endpoint)
            return responses[endpoint]?.let { tClass.cast(JsonParser.parseString(it).asJsonObject) }
        }
    }

    @Test fun modpackDependencyRespectsAuthorRestrictionBeforeGettingFile() {
        val api = FakeApi(mapOf("mods/12" to """{"data":{"allowModDistribution":false}}"""))
        assertNull(CurseForgeCommonUtils.getDownloadUrl(api, 12, 34))
        assertEquals(listOf("mods/12"), api.requested)
    }

    @Test fun fileDownloadUsesOnlyOfficialMetadataNotInventedCdnPath() {
        val api = FakeApi(mapOf(
            "mods/12" to """{"data":{"allowModDistribution":true}}""",
            "mods/12/files/34" to """{"data":{"id":34,"fileName":"mod.jar","isAvailable":true,"downloadUrl":null}}"""
        ))
        assertNull(CurseForgeCommonUtils.getDownloadUrl(api, 12, 34))
        assertEquals(listOf("mods/12", "mods/12/files/34"), api.requested)
    }

    @Test fun permittedDependencyReturnsExactPublishedDownloadUrl() {
        val file = "https://mediafilez.forgecdn.net/files/12/34/mod.jar"
        val api = FakeApi(mapOf(
            "mods/12" to """{"data":{"allowModDistribution":true}}""",
            "mods/12/files/34" to """{"data":{"isAvailable":true,"downloadUrl":"$file"}}"""
        ))
        assertEquals(file, CurseForgeCommonUtils.getDownloadUrl(api, 12, 34))
        assertEquals(listOf("mods/12", "mods/12/files/34"), api.requested)
    }
}
