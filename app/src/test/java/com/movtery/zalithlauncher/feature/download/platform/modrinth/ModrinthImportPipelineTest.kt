package com.movtery.zalithlauncher.feature.download.platform.modrinth

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.movtery.zalithlauncher.context.ContextExecutor
import com.movtery.zalithlauncher.feature.download.enums.ModLoader
import com.movtery.zalithlauncher.feature.version.VersionConfig
import com.movtery.zalithlauncher.setting.Settings
import com.movtery.zalithlauncher.utils.path.PathManager
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class)
class ModrinthImportPipelineTest {
    @Rule @JvmField val folder=TemporaryFolder()
    @Before fun init(){
        val app=ApplicationProvider.getApplicationContext<Application>()
        ContextExecutor.setApplication(app)
        app.applicationInfo.nativeLibraryDir=app.cacheDir.absolutePath
        PathManager.initContextConstants(app)
        Settings.refreshSettings()
    }
    // This test enters the importer below its production install-task owner. The
    // remote/local callers clear this same key in their finally paths.
    @After fun clearImportProgress() {
        com.kdt.mcgui.ProgressLayout.clearProgress(com.kdt.mcgui.ProgressLayout.INSTALL_RESOURCE)
    }
    private val metadata="""{"id":"1.21.1","mainClass":"net.minecraft.client.main.Main","downloads":{"client":{}}}""".toByteArray()
    private fun archive(name:String,dependencies:String,files:String="[]"):File {
        val file=folder.newFile("$name.mrpack")
        ZipOutputStream(file.outputStream()).use{zip->
            zip.putNextEntry(ZipEntry("modrinth.index.json"))
            zip.write("""{"game":"minecraft","formatVersion":1,"versionId":"1","name":"$name","files":$files,"dependencies":$dependencies}""".toByteArray());zip.closeEntry()
            zip.putNextEntry(ZipEntry("overrides/config/prism-import-check.txt"));zip.write(name.toByteArray());zip.closeEntry()
            zip.putNextEntry(ZipEntry("client-overrides/config/client.txt"));zip.write("client".toByteArray());zip.closeEntry()
            zip.putNextEntry(ZipEntry("server-overrides/config/server.txt"));zip.write("server".toByteArray());zip.closeEntry()
        }
        return file
    }
    @Test fun vanillaAndFabricImportsPublishIsolatedIndependentDestinations(){
        val versions=folder.newFolder("versions")
        val existing=File(versions,"Existing").apply{mkdirs()}
        File(existing,"world.dat").writeText("preserve")
        val vanilla=File(versions,"Vanilla")
        val fabric=File(versions,"Fabric")
        val one=ModrinthModPackInstallHelper.installZip(archive("Vanilla","""{"minecraft":"1.21.1"}""",
            """[{"path":"mods/server.jar","env":{"client":"unsupported"}}]"""),vanilla,{assertEquals("1.21.1",it);metadata},{files,_ -> assertTrue(files.isEmpty())})
        val two=ModrinthModPackInstallHelper.installZip(archive("Fabric","""{"minecraft":"1.21.1","fabric-loader":"0.15.11"}"""),fabric,
            {throw AssertionError("Fabric must use actual loader install")},{files,_ -> assertTrue(files.isEmpty())})
        assertTrue(one.isVanilla)
        assertEquals("1.21.1",one.minecraftVersion)
        assertEquals(ModLoader.FABRIC,two.modLoader)
        assertEquals("0.15.11",two.modLoaderVersion)
        assertArrayEquals(metadata,File(vanilla,"Vanilla.json").readBytes())
        assertEquals("Vanilla",File(vanilla,"config/prism-import-check.txt").readText())
        assertEquals("Fabric",File(fabric,"config/prism-import-check.txt").readText())
        assertTrue(VersionConfig.parseConfig(vanilla).isIsolation())
        assertTrue(VersionConfig.parseConfig(fabric).isIsolation())
        assertFalse(File(vanilla,"config/server.txt").exists())
        assertFalse(File(vanilla,"mods/server.jar").exists())
        assertEquals("preserve",File(existing,"world.dat").readText())
        assertThrows(IOException::class.java){
            ModrinthModPackInstallHelper.installZip(archive("Overwrite","""{"minecraft":"1.21.1"}"""),existing,{metadata},{_,_->})
        }
        assertEquals("preserve",File(existing,"world.dat").readText())
    }
    @Test fun failedExtractionOrDownloadDoesNotBlockRetry(){
        val versions=folder.newFolder("versions")
        val dest=File(versions,"Retry")
        val pack=archive("Retry","""{"minecraft":"1.21.1"}""")
        assertThrows(IOException::class.java){
            ModrinthModPackInstallHelper.installZip(pack,dest,{metadata},{_,stage->
                File(stage,"partial").writeText("incomplete")
                throw IOException("network unavailable")
            })
        }
        assertFalse(dest.exists())
        assertFalse(versions.parentFile!!.list()!!.any{it.startsWith(".prism-mrpack-")})
        assertTrue(ModrinthModPackInstallHelper.installZip(pack,dest,{metadata},{_,_->}).isVanilla)
        assertTrue(File(dest,"Retry.json").exists())
    }
}
