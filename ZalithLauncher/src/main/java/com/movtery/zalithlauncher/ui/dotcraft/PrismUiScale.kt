package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.content.res.Configuration
import android.util.DisplayMetrics
import kotlin.math.roundToInt

/**
 * Launcher-only resource density. The game activity, system density and Minecraft
 * resolution settings are deliberately untouched. A fresh Activity context is used
 * after applying so native controls, XML resources, text, menus and dialogs reflow.
 */
object PrismUiScale {
    const val DEFAULT = 100
    const val MIN = 50
    const val MAX = 120
    const val STEP = 5
    private const val PREFS = "dotcraft_launcher_ui"
    private const val KEY = "interface_scale_percent"

    @JvmStatic fun normalize(percent: Int): Int =
        (((percent.coerceIn(MIN, MAX) - MIN).toFloat() / STEP).roundToInt() * STEP + MIN)
            .coerceIn(MIN, MAX)

    private fun prefs(context: Context) =
        (context.applicationContext ?: context).getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @JvmStatic fun get(context: Context): Int =
        normalize(runCatching { prefs(context).getInt(KEY, DEFAULT) }.getOrDefault(DEFAULT))

    /** Commit before recreation, so a failed write cannot leave the UI in an inconsistent state. */
    @JvmStatic fun save(context: Context, percent: Int): Boolean =
        prefs(context).edit().putInt(KEY, normalize(percent)).commit()

    @JvmStatic fun wrap(context: Context): Context = withScale(context, get(context))

    @JvmStatic fun withScale(base: Context, requested: Int): Context {
        val percent = normalize(requested)
        if (percent == DEFAULT) return base
        val source = base.resources.configuration.densityDpi.takeIf { it > 0 }
            ?: base.resources.displayMetrics.densityDpi.takeIf { it > 0 }
            ?: DisplayMetrics.DENSITY_DEFAULT
        // Do not modify the global Resources object or physical pixel dimensions.
        // Leave screen-size qualifiers alone so legacy smallest-width resources do
        // not compensate for the user's chosen smaller density.
        val override = Configuration().apply {
            densityDpi = (source * percent / 100f).roundToInt().coerceAtLeast(1)
        }
        return base.createConfigurationContext(override)
    }
}
