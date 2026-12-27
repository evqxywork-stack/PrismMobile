package com.movtery.zalithlauncher.feature.download.platform.modrinth

import android.app.Activity
import com.kdt.mcgui.ProgressLayout
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.download.enums.ModLoader
import com.movtery.zalithlauncher.feature.download.install.InstallHelper
import com.movtery.zalithlauncher.feature.download.item.ModLoaderWrapper
import com.movtery.zalithlauncher.feature.download.item.VersionItem
import com.movtery.zalithlauncher.feature.mod.modpack.install.ModPackUtils.Companion.verifyModrinthIndex
import com.movtery.zalithlauncher.feature.version.VersionConfig
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.feature.world.ModpackWorldProtection
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.modloaders.modpacks.api.ModDownloader
import net.kdt.pojavlaunch.modloaders.modpacks.models.ModrinthIndex
import net.kdt.pojavlaunch.progresskeeper.DownloaderProgressWrapper
import net.kdt.pojavlaunch.tasks.AsyncMinecraftDownloader
import net.kdt.pojavlaunch.tasks.MinecraftDownloader
import net.kdt.pojavlaunch.utils.ZipUtils
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.zip.ZipFile

class ModrinthModPackInstallHelper {
    companion object {
        @Throws(Exception::class)
        fun startInstall(versionItem: VersionItem, customName: String): ModLoaderWrapper? {
            return InstallHelper.installModPack(versionItem, customName) { modpackFile, targetPath ->
                if(versionItem is OptimizedPackCatalog.VerifiedVersion) versionItem.verify(modpackFile)
                installZip(modpackFile,targetPath,OfficialPackMinecraft::metadata,::downloadClientFiles,(versionItem as? OptimizedPackCatalog.VerifiedVersion)?.game)
            }
        }

        /** A new sibling staging directory is the only destination of extraction and downloads.
         * Never publish an incomplete pack on parse, download, metadata or extraction failure. */
        @Throws(Exception::class)
        fun installZip(packFile: File, targetPath: File): ModLoaderWrapper? =
            installZip(packFile,targetPath,OfficialPackMinecraft::metadata,::downloadClientFiles)

        internal fun installZip(packFile:File,targetPath:File,
                                vanillaMetadata:(String)->ByteArray,
                                download:(List<ModrinthIndex.ModrinthIndexFile>,File)->Unit, expectedGame:String?=null):ModLoaderWrapper {
            ModpackWorldProtection.requireFreshDestination(targetPath)
            ZipFile(packFile).use { zip ->
                require(zip.size()<=100000){"Modpack has too many archive entries"}
                val indexEntry=zip.getEntry("modrinth.index.json")?:throw IOException("Missing Modrinth manifest")
                require(!indexEntry.isDirectory&&indexEntry.size in 1..(8L*1024*1024)){"Invalid Modrinth manifest"}
                val index=zip.getInputStream(indexEntry).bufferedReader().use {
                    Tools.GLOBAL_GSON.fromJson(it,ModrinthIndex::class.java)
                } ?: throw IOException("Missing Modrinth manifest")
                require(verifyModrinthIndex(index)){"Unsupported Modrinth manifest"}
                // Resolve/validate the requested dependency route before any writes.
                val loader=resolve(index)
                require(expectedGame==null||expectedGame==loader.minecraftVersion){"Pack metadata does not match the selected game version"}
                val metadata=if(loader.isVanilla) vanillaMetadata(loader.minecraftVersion) else null
                ModpackWorldProtection.validateArchive(zip)
                val files=clientFiles(index)
                val reserved=VersionsManager.getZalithVersionPath(targetPath).name
                fun rejectLauncherFile(path:String){
                    val first=path.substringBefore('/')
                    require(!first.equals(reserved,true) && !first.equals("${targetPath.name}.json",true) &&
                        !first.equals("${targetPath.name}.jar",true)){"Pack may not supply launcher-managed metadata"}
                }
                files.forEach{rejectLauncherFile(it.path)}
                zip.entries().asSequence().filter{!it.isDirectory}.forEach{
                    val prefix=listOf("overrides/","client-overrides/").firstOrNull{p->it.name.startsWith(p)}
                    if(prefix!=null)rejectLauncherFile(it.name.removePrefix(prefix))
                }
                val root=targetPath.absoluteFile.parentFile?:throw IOException("No instance root")
                require(!Files.isSymbolicLink(root.toPath())){"Unsafe instance root"}
                if(!root.isDirectory&&!root.mkdirs())throw IOException("Cannot create instances folder")
                // Stage outside the versions directory: a version refresh cannot discover/modify it.
                val stagingRoot=root.canonicalFile.parentFile?:throw IOException("No staging root")
                val stage=Files.createTempDirectory(stagingRoot.toPath(),".prism-mrpack-").toFile()
                var published=false
                try {
                    download(files,stage)
                    // Guard against silent interruption, invalid URLs or incomplete downloads.
                    if(Thread.currentThread().isInterrupted)throw IOException("Modpack download cancelled")
                    files.forEach{entry->verifyClientFile(entry,File(stage,entry.path))}
                    ProgressLayout.setProgress(ProgressLayout.INSTALL_RESOURCE,0,R.string.modpack_download_applying_overrides,1,2)
                    ZipUtils.zipExtract(zip,"overrides/",stage)
                    ProgressLayout.setProgress(ProgressLayout.INSTALL_RESOURCE,50,R.string.modpack_download_applying_overrides,2,2)
                    ZipUtils.zipExtract(zip,"client-overrides/",stage)
                    VersionConfig.createIsolation(stage).saveWithThrowable()
                    if(metadata!=null)Files.write(File(stage,"${targetPath.name}.json").toPath(),metadata,StandardOpenOption.CREATE_NEW)
                    ModpackWorldProtection.requireFreshDestination(targetPath)
                    // No REPLACE_EXISTING: a concurrent or incomplete instance is never overwritten.
                    Files.move(stage.toPath(),File(root.canonicalFile,targetPath.name).toPath())
                    published=true
                    return loader
                } finally {
                    if(!published)stage.deleteRecursively()
                }
            }
        }

        internal fun resolve(index:ModrinthIndex):ModLoaderWrapper {
            val dependencies=index.dependencies?:throw IOException("Missing modpack dependencies")
            val mc=dependencies["minecraft"]?.takeIf{it.matches(Regex("[A-Za-z0-9._+-]{1,64}"))}
                ?:throw IOException("Missing Minecraft dependency")
            val loaders=mapOf("forge" to ModLoader.FORGE,"neoforge" to ModLoader.NEOFORGE,
                "fabric-loader" to ModLoader.FABRIC,"quilt-loader" to ModLoader.QUILT)
            require(dependencies.keys.all{it=="minecraft"||it in loaders}){"Unknown modpack dependency"}
            val present=loaders.entries.filter{it.key in dependencies}
            require(present.size<=1){"Multiple mod loaders in one pack"}
            val loader=present.singleOrNull()?:return ModLoaderWrapper(ModLoader.ALL,"",mc)
            val version=dependencies[loader.key]?.takeIf{it.matches(Regex("[A-Za-z0-9._+-]{1,128}"))}
                ?:throw IOException("Invalid mod loader version")
            return ModLoaderWrapper(loader.value,version,mc)
        }

        internal fun clientFiles(index:ModrinthIndex):List<ModrinthIndex.ModrinthIndexFile>{
            val files=index.files?:throw IOException("Missing modpack file list")
            require(files.size<=100000){"Too many modpack files"}
            val seen=hashSetOf<String>()
            return files.filter{item->
                ModpackWorldProtection.requireSafeRelativePath(item.path)
                if(item.env?.client=="unsupported")return@filter false
                require(item.env?.client.let{it==null||it in setOf("required","optional")}){"Unknown client environment"}
                require(seen.add(item.path)){"Duplicate modpack file"}
                require(item.fileSize>=0 && item.hashes?.sha1.orEmpty().matches(Regex("[A-Fa-f0-9]{40}")) &&
                    item.hashes?.sha512.orEmpty().matches(Regex("[A-Fa-f0-9]{128}"))){"Missing file integrity metadata"}
                require(item.downloads?.isNotEmpty()==true&&item.downloads.all{
                    runCatching{java.net.URI(it).let{u->u.scheme=="https"&&u.host!=null&&u.userInfo==null&&u.port==-1}}.getOrDefault(false)
                }){"Unsafe modpack download URL"}
                true
            }
        }

        private fun downloadClientFiles(files:List<ModrinthIndex.ModrinthIndexFile>,stage:File){
            if(files.isEmpty())return
            val downloader=ModDownloader(stage)
            files.forEach{downloader.submitDownload(it.fileSize,it.path,it.hashes.sha1,*it.downloads)}
            downloader.awaitFinish(DownloaderProgressWrapper(R.string.modpack_download_downloading_mods,ProgressLayout.INSTALL_RESOURCE))
        }

        internal fun digest(file:File,algorithm:String):String{
            val digest=MessageDigest.getInstance(algorithm)
            file.inputStream().buffered().use{input->
                val buffer=ByteArray(8192)
                while(true){val n=input.read(buffer);if(n<0)break;if(n>0)digest.update(buffer,0,n)}
            }
            return digest.digest().joinToString(""){"%02x".format(it)}
        }

        private fun verifyClientFile(entry:ModrinthIndex.ModrinthIndexFile,file:File){
            require(Files.isRegularFile(file.toPath(),LinkOption.NOFOLLOW_LINKS)&&file.length()==entry.fileSize.toLong()&&
                digest(file,"SHA-1").equals(entry.hashes.sha1,true)&&digest(file,"SHA-512").equals(entry.hashes.sha512,true)){"Modpack file integrity failed: ${entry.path}"}
        }

        /** Vanilla import already has verified official metadata in its own folder. Download using
         * that exact local instance, not a similarly named pre-existing vanilla folder. */
        @JvmStatic fun startVanillaInstall(activity:Activity,customName:String){
            MinecraftDownloader().start(null,customName,object:AsyncMinecraftDownloader.DoneListener{
                override fun onDownloadDone(){VersionsManager.refresh("Vanilla modpack install")}
                override fun onDownloadFailed(throwable:Throwable){
                    activity.runOnUiThread{Tools.showErrorRemote(activity,R.string.modpack_install_download_failed,throwable)}
                    // Actual metadata and pack files are valid; normal launch can retry incomplete game downloads.
                    VersionsManager.refresh("Vanilla modpack download retry")
                }
            })
        }
    }
}
