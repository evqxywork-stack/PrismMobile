package com.movtery.zalithlauncher.feature.mod

import java.io.File

class ModUtils {
    companion object {
        const val JAR_FILE_SUFFIX: String = ".jar"
        const val DISABLE_JAR_FILE_SUFFIX: String = "$JAR_FILE_SUFFIX.disabled"

        @JvmStatic
        fun disableMod(file: File?):Boolean=toggle(file,false)
        @JvmStatic
        fun enableMod(file: File?):Boolean=toggle(file,true)
        private fun toggle(file:File?,enabled:Boolean):Boolean{
            val target=file?:return false
            val parent=target.parentFile?:return false
            return runCatching{PrismModAudit.setEnabled(parent,target,enabled)}.isSuccess
        }
    }
}
