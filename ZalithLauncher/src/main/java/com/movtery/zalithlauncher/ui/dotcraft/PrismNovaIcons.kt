package com.movtery.zalithlauncher.ui.dotcraft

import com.movtery.zalithlauncher.R

/** Original thin-line navigation glyphs. Actual instance, skin, mod and brand artwork is untouched. */
object PrismNovaIcons {
    fun resolve(id:Int):Int=when(id){
        R.drawable.dc_prism_minecraft->R.drawable.nova_library
        R.drawable.dc_prism_centralmods,R.drawable.dc_prism_loadermods,R.drawable.dc_prism_resourcepacks,R.drawable.dc_prism_shaderpacks->R.drawable.nova_mods
        R.drawable.dc_prism_accounts,R.drawable.dc_prism_noaccount->R.drawable.nova_person
        R.drawable.dc_prism_viewfolder,R.drawable.dc_prism_worlds->R.drawable.nova_folder
        R.drawable.dc_prism_instance_settings,R.drawable.dc_prism_settings->R.drawable.nova_gear
        R.drawable.dc_prism_new->R.drawable.nova_plus
        R.drawable.dc_prism_launch->R.drawable.nova_play
        R.drawable.dc_prism_about,R.drawable.dc_prism_help->R.drawable.nova_info
        R.drawable.dc_prism_log->R.drawable.nova_log
        R.drawable.dc_prism_tag->R.drawable.nova_tag
        R.drawable.dc_prism_copy->R.drawable.nova_copy
        R.drawable.dc_prism_delete->R.drawable.nova_delete
        R.drawable.dc_prism_export->R.drawable.nova_export
        R.drawable.dc_prism_shortcut->R.drawable.nova_link
        R.drawable.dc_prism_refresh,R.drawable.dc_prism_checkupdate->R.drawable.nova_refresh
        R.drawable.dc_prism_status_good->R.drawable.nova_check
        R.drawable.dc_prism_status_bad->R.drawable.nova_close
        R.drawable.dc_prism_language,R.drawable.dc_prism_proxy,R.drawable.dc_prism_server->R.drawable.nova_globe
        R.drawable.dc_prism_externaltools,R.drawable.dc_prism_custom_commands,R.drawable.dc_prism_environment_variables->R.drawable.nova_code
        R.drawable.dc_prism_screenshots->R.drawable.nova_video
        R.drawable.dc_prism_notes,R.drawable.dc_prism_rename->R.drawable.nova_notes
        else->id
    }
}
