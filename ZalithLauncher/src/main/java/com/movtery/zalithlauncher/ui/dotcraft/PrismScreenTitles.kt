package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import androidx.fragment.app.Fragment
import com.movtery.zalithlauncher.R

/** Localized titles for the remaining mobile/legacy screen shell. Embedded pages never change host chrome. */
object PrismScreenTitles {
    private val known = mapOf(
        "FilesFragment" to R.string.prism_screen_files,
        "ControlButtonFragment" to R.string.prism_screen_controls,
        "ControlSettingsFragment" to R.string.prism_screen_control_settings,
        "CustomBackgroundFragment" to R.string.prism_screen_background,
        "CustomMouseFragment" to R.string.prism_screen_mouse,
        "GamepadMapperFragment" to R.string.prism_screen_gamepad,
        "MicrosoftLoginFragment" to R.string.prism_screen_microsoft,
        "AboutFragment" to R.string.prism_screen_about,
        "AboutInfoPageFragment" to R.string.prism_screen_about,
        "AboutSponsorPageFragment" to R.string.prism_screen_sponsors,
        "AccountFragment" to R.string.prism_screen_accounts,
        "SettingsFragment" to R.string.prism_screen_settings,
        "AbstractSettingsFragment" to R.string.prism_screen_settings,
        "GameSettingsFragment" to R.string.prism_screen_game_settings,
        "LauncherSettingsFragment" to R.string.prism_screen_settings,
        "VideoSettingsFragment" to R.string.prism_screen_graphics,
        "ExperimentalSettingsFragment" to R.string.prism_screen_experimental,
        "VersionManagerFragment" to R.string.prism_screen_instance,
        "VersionConfigFragment" to R.string.prism_screen_instance,
        "VersionSelectorFragment" to R.string.prism_screen_new_instance,
        "VersionsListFragment" to R.string.prism_screen_versions,
        "InstallGameFragment" to R.string.prism_screen_install,
        "DownloadFragment" to R.string.prism_screen_downloads,
        "DownloadModFragment" to R.string.prism_screen_mods,
        "ModDownloadFragment" to R.string.prism_screen_mods,
        "ModPackDownloadFragment" to R.string.prism_screen_modpacks,
        "ResourcePackDownloadFragment" to R.string.prism_screen_resources,
        "ShaderPackDownloadFragment" to R.string.prism_screen_shaders,
        "WorldDownloadFragment" to R.string.prism_screen_worlds,
        "ModsFragment" to R.string.prism_screen_mod_manager,
        "ModListFragment" to R.string.prism_screen_mod_manager,
        "DownloadFabricFragment" to R.string.prism_screen_fabric,
        "DownloadFabricLikeFragment" to R.string.prism_screen_fabric,
        "DownloadForgeFragment" to R.string.prism_screen_forge,
        "DownloadNeoForgeFragment" to R.string.prism_screen_neoforge,
        "DownloadOptiFineFragment" to R.string.prism_screen_optifine,
        "DownloadQuiltFragment" to R.string.prism_screen_quilt,
        "DownloadFabricApiFragment" to R.string.prism_screen_fabric_api,
        "DownloadQuiltApiFragment" to R.string.prism_screen_quilt_api,
        "DownloadFabricLikeApiModFragment" to R.string.prism_screen_loader_api
    )
    @JvmStatic fun title(context: Context, fragmentName: String): String {
        val label = known[fragmentName]?.let { context.getString(it) } ?: context.getString(R.string.prism_screen_generic)
        return context.getString(R.string.prism_screen_title, label)
    }

    /** ViewPager/nested dialog pages do not own the main launcher toolbar. */
    @JvmStatic fun ownsLauncherChrome(fragment: Fragment): Boolean =
        fragment.parentFragment == null && fragment.id == R.id.container_fragment
}
