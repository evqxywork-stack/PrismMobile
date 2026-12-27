package com.movtery.zalithlauncher.feature.appearance

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.movtery.zalithlauncher.R

/** Android app-drawer/home-screen activity aliases. PackageManager is the persistent source of truth. */
object LauncherIconManager {
    enum class Mode(val alias: String, val icon: Int, val enabledByDefault: Boolean = false) {
        MOBILE("com.movtery.zalithlauncher.icon.LauncherMobile", R.mipmap.ic_launcher, true),
        CLASSIC("com.movtery.zalithlauncher.icon.LauncherClassic", R.mipmap.ic_launcher_classic),
        GRASS("com.movtery.zalithlauncher.icon.LauncherGrass", R.mipmap.ic_launcher_grass),
        MINIMAL("com.movtery.zalithlauncher.icon.LauncherMinimal", R.mipmap.ic_launcher_minimal)
    }

    fun component(context: Context, mode: Mode) = ComponentName(context.packageName, mode.alias)
    private fun stateIsEnabled(mode: Mode, state: Int): Boolean = when (state) {
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> mode.enabledByDefault
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        else -> false
    }
    fun enabledModes(context: Context): List<Mode> = Mode.entries.filter { mode ->
        runCatching { stateIsEnabled(mode, context.packageManager.getComponentEnabledSetting(component(context, mode))) }.getOrDefault(false)
    }
    fun current(context: Context): Mode? = enabledModes(context).singleOrNull()

    /** Enable the selected alias before disabling alternatives, or perform the whole change atomically on API 33+.
     * Never disable SplashActivity itself: existing pinned instance shortcuts use its explicit component. */
    @Synchronized
    fun select(context: Context, desired: Mode): Boolean {
        val pm = context.packageManager
        val components = Mode.entries.associateWith { component(context, it) }
        val before = runCatching {
            // Validate that all aliases exist before mutating any component settings.
            components.values.forEach { pm.getActivityInfo(it, PackageManager.MATCH_DISABLED_COMPONENTS) }
            components.mapValues { (_, component) -> pm.getComponentEnabledSetting(component) }
        }.getOrNull() ?: return false
        if (enabledModes(context) == listOf(desired)) return true
        val flags = PackageManager.DONT_KILL_APP
        fun stateFor(mode: Mode) = if (mode == desired) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        val success = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // Android's batch operation is atomic. Some platform test/compatibility implementations
                // may not implement the batch operation; verify through the actual component state.
                runCatching {
                    pm.setComponentEnabledSettings(components.map { (mode, c) -> PackageManager.ComponentEnabledSetting(c,stateFor(mode),flags) })
                }
            }
            if (enabledModes(context) != listOf(desired)) {
                pm.setComponentEnabledSetting(components.getValue(desired), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, flags)
                check(desired in enabledModes(context))
                components.filterKeys { it != desired }.forEach { (_, c) -> pm.setComponentEnabledSetting(c,PackageManager.COMPONENT_ENABLED_STATE_DISABLED,flags) }
            }
            enabledModes(context) == listOf(desired)
        }.getOrDefault(false)
        if (success) return true
        // Rollback is enable-first too. If the previous state was already invalid, fall back to Mobile.
        runCatching {
            val previousEnabled = before.filter { (mode,state) -> stateIsEnabled(mode,state) }.keys
            val restore = previousEnabled.ifEmpty { setOf(Mode.MOBILE) }
            restore.forEach { pm.setComponentEnabledSetting(components.getValue(it),PackageManager.COMPONENT_ENABLED_STATE_ENABLED,flags) }
            if (enabledModes(context).any { it in restore }) {
                components.filterKeys { it !in restore }.forEach { (_,c) -> pm.setComponentEnabledSetting(c,PackageManager.COMPONENT_ENABLED_STATE_DISABLED,flags) }
            }
        }
        return false
    }
}
