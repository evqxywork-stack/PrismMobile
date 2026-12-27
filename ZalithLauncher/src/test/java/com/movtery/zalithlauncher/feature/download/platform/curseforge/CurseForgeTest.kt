package com.movtery.zalithlauncher.feature.download.platform.curseforge

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class CurseForgeTest {
    private fun obj(s: String) = JsonParser.parseString(s).asJsonObject

    @Test fun officialRequestAssemblyEncodesQueryAndKeepsKeyOutOfUrl() {
        val url = CurseForgeApi.url("mods/search", hashMapOf<String, Any>(
            "gameId" to 432, "searchFilter" to "a+b & c", "pageSize" to 20
        ))
        assertEquals("api.curseforge.com", url.host)
        assertEquals("https", url.protocol)
        assertEquals("/v1/mods/search", url.path)
        assertTrue(url.query.contains("searchFilter=a%2Bb+%26+c"))
        assertTrue(url.query.contains("gameId=432"))
        assertFalse(url.toString().contains("x-api-key"))
    }

    @Test fun requestRejectsRedirectInjectionAndTraversal() {
        for (endpoint in listOf("https://evil.example/", "../mods", "mods?x=1", "/mods")) {
            assertThrows(IllegalArgumentException::class.java) { CurseForgeApi.url(endpoint, null) }
        }
    }

    @Test fun credentialsAndStatusCodesAreClassifiedWithoutSecretContent() {
        assertFalse(CurseForgeCredentials.validFormat(null))
        assertFalse(CurseForgeCredentials.validFormat(""))
        assertFalse(CurseForgeCredentials.validFormat("abc\r\nInjected"))
        assertTrue(CurseForgeCredentials.validFormat("synthetic-key-for-format-test"))
        assertEquals(CurseForgeApi.Failure.AUTH, CurseForgeApi.classify(401))
        assertEquals(CurseForgeApi.Failure.AUTH, CurseForgeApi.classify(403))
        assertEquals(CurseForgeApi.Failure.RATE_LIMIT, CurseForgeApi.classify(429))
        assertEquals(CurseForgeApi.Failure.NOT_FOUND, CurseForgeApi.classify(404))
        assertEquals(CurseForgeApi.Failure.NETWORK, CurseForgeApi.classify(302))
    }

    @Test fun blockedAndMissingDownloadsAreNeverSynthesized() {
        val project = obj("""{"allowModDistribution":false}""")
        assertFalse(CurseForgeCommonUtils.distributionAllowed(project))
        assertTrue(CurseForgeCommonUtils.distributionAllowed(obj("""{"allowModDistribution":null}""")))
        assertNull(CurseForgeCommonUtils.permittedDownloadUrl(obj("""{"isAvailable":true,"downloadUrl":null,"id":123,"fileName":"mod.jar"}""")))
        assertNull(CurseForgeCommonUtils.permittedDownloadUrl(obj("""{"isAvailable":false,"downloadUrl":"https://edge.forgecdn.net/files/123/mod.jar"}""")))
        assertNull(CurseForgeCommonUtils.permittedDownloadUrl(obj("""{"isAvailable":true,"downloadUrl":"http://edge.forgecdn.net/files/123/mod.jar"}""")))
        assertNull(CurseForgeCommonUtils.permittedDownloadUrl(obj("""{"isAvailable":true,"downloadUrl":"https://forgecdn.net.evil.example/mod.jar"}""")))
        assertEquals("https://edge.forgecdn.net/files/123/mod.jar",
            CurseForgeCommonUtils.permittedDownloadUrl(obj("""{"isAvailable":true,"downloadUrl":"https://edge.forgecdn.net/files/123/mod.jar"}""")))
    }
}
