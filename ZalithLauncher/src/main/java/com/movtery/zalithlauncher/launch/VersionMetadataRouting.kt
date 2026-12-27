package com.movtery.zalithlauncher.launch

/** Folder names are not evidence of which client an imported instance contains. */
object VersionMetadataRouting {
    fun useListed(localExists:Boolean,folder:String,localId:String?,inheritsFrom:String?):Boolean =
        !localExists || (localId==folder && inheritsFrom.isNullOrBlank())
}
