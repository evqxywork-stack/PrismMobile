package com.movtery.zalithlauncher.ui.dotcraft

import com.google.gson.JsonParser
import com.movtery.zalithlauncher.feature.download.platform.modrinth.ModrinthCommonUtils
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class NovaCatalogPresentationTest {
    @Test fun downloadCountsUseThousandsNotTenThousands(){
        assertEquals("309 млн",NovaDownloadCount.format(309_000_000L,Locale.forLanguageTag("ru")))
        assertEquals("7,8 млн",NovaDownloadCount.format(7_757_740L,Locale.forLanguageTag("ru")))
        assertEquals("26,8 тыс.",NovaDownloadCount.format(26_800L,Locale.forLanguageTag("ru")))
        assertEquals("987",NovaDownloadCount.format(987L,Locale.US))
        assertEquals("1.2 B",NovaDownloadCount.format(1_200_000_000L,Locale.US))
    }
    @Test fun galleryUsesRealFeaturedCdnAndFallsBackWithoutInventingImages(){
        fun preview(json:String)=ModrinthCommonUtils.searchGalleryPreview(JsonParser.parseString(json).asJsonObject)
        val a="https://cdn.modrinth.com/data/test/images/a.png"
        val b="https://cdn.modrinth.com/data/test/images/b.png"
        assertEquals(a,preview("""{"featured_gallery":"$a","gallery":["$b"]}"""))
        assertEquals(b,preview("""{"featured_gallery":null,"gallery":["http://cdn.modrinth.com/a.png","$b"]}"""))
        assertNull(preview("""{"featured_gallery":"https://untrusted.example.com/a.png","gallery":["https://cdn.modrinth.com.evil.example/a.png"]}"""))
        assertNull(preview("""{"gallery":[]}"""))
        assertNull(preview("""{}"""))
    }
}
