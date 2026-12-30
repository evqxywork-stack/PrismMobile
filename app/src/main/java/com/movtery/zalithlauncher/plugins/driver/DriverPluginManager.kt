package com.movtery.zalithlauncher.plugins.driver

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import com.movtery.zalithlauncher.setting.AllSettings
import java.io.File

/**
 * Existing Zalith/FCL native driver plugin protocol.
 * Only installed applications with a matching extracted ARM64 Vulkan library are listed;
 * never extract/load arbitrary archives supplied by a network source.
 */
object DriverPluginManager {
    private val driverList: MutableList<Driver> = mutableListOf()
    private lateinit var currentDriver: Driver
    @JvmStatic @Synchronized fun getDriverNameList(): List<String> = driverList.map { it.driver }
    @Synchronized fun entries(): List<Driver> = driverList.toList()

    @JvmStatic @Synchronized fun setDriverByName(driverName: String) {
        currentDriver = driverList.find { it.driver == driverName }
            ?: driverList.filter { it.label == driverName }.singleOrNull()
            ?: driverList.firstOrNull { it.driver == "System Vulkan" }
            ?: driverList.first()
    }
    @JvmStatic @Synchronized fun getDriver(): Driver = currentDriver

    @Synchronized fun initDriver(context: Context, reset: Boolean) {
        if (reset || driverList.isEmpty()) {
            driverList.clear()
            val path=context.applicationInfo.nativeLibraryDir
            val version=if(arm64Library(File(path,"libvulkan_freedreno.so"))) "Mesa 24.3.4 (769e51468b)" else null
            driverList.add(Driver("Turnip", path, "Turnip (automatic)",version))
            driverList.add(Driver("System Vulkan", path,version=Build.VERSION.RELEASE?.let{"Android $it"}))
            driverList.add(Driver("Bundled Turnip (force)", path,version=version))
        }
        setDriverByName(AllSettings.driver.getValue())
    }

    /** Refresh the inventory without touching the renderer plugin registry. */
    @Synchronized fun refresh(context:Context) {
        initDriver(context,true)
        @Suppress("DEPRECATION")
        context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN),PackageManager.GET_META_DATA)
            .forEach { parsePlugin(context,it.activityInfo.applicationInfo) }
        setDriverByName(AllSettings.driver.getValue())
    }

    @Synchronized fun parsePlugin(context:Context,info: ApplicationInfo) {
        if (info.flags and ApplicationInfo.FLAG_SYSTEM != 0 || info.packageName==context.packageName ||
            Build.VERSION.SDK_INT<28 || !Build.SUPPORTED_ABIS.contains("arm64-v8a")) return
        val meta=info.metaData ?: return
        if(!meta.getBoolean("fclPlugin",false))return
        val label=meta.getString("driver")?.trim()?.takeIf{it.isNotBlank()&&it.length<=100&&it.none{c->c.isISOControl()}}?:return
        val path=info.nativeLibraryDir?.takeIf{it.isNotBlank()}?:return
        // This is the exact library the existing driver_helper loads.
        if(!arm64Library(File(path,"libvulkan_freedreno.so")))return
        val id="Plugin: ${info.packageName}"
        if(driverList.any{it.driver==id})return
        val version=runCatching{context.packageManager.getPackageInfo(info.packageName,0).versionName}.getOrNull()
        driverList.add(Driver(id,path,label,version,info.packageName))
    }

    internal fun arm64Library(file:File):Boolean=runCatching{
        if(!file.isFile || file.length()<64 || java.nio.file.Files.isSymbolicLink(file.toPath())) return false
        file.inputStream().use{input->
            val header=ByteArray(20)
            var offset=0
            while(offset<header.size){val n=input.read(header,offset,header.size-offset);if(n<=0)return false;offset+=n}
            // ELF64 little endian, ET_DYN, AArch64. Presence/ABI is not a GPU compatibility guarantee.
            header[0]==0x7f.toByte() && header[1]==69.toByte() && header[2]==76.toByte() && header[3]==70.toByte() &&
                header[4]==2.toByte() && header[5]==1.toByte() && header[16]==3.toByte() &&
                header[17]==0.toByte() && header[18]==183.toByte() && header[19]==0.toByte()
        }
    }.getOrDefault(false)
}
