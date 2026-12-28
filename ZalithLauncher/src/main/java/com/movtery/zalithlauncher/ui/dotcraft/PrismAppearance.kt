package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import androidx.annotation.VisibleForTesting

/**
 * Classic is the only shipped interface. Previous style records and concept
 * preferences are intentionally left untouched for archival purposes, but
 * neither launcher nor game process reads them to select an interface.
 *
 * The archived concept rendering paths remain testable without exposing a
 * setting, intent, or persisted switch in the application.
 */
object PrismAppearance {
    enum class Mode { CLASSIC, NOVA, NEXT }

    @Volatile private var conceptPreview: Mode? = null

    @JvmStatic fun get(@Suppress("UNUSED_PARAMETER") context: Context): Mode =
        conceptPreview ?: Mode.CLASSIC
    @JvmStatic fun isModern(context: Context) = get(context) != Mode.CLASSIC
    @JvmStatic fun isNova(context: Context) = get(context) == Mode.NOVA
    @JvmStatic fun isNext(context: Context) = get(context) == Mode.NEXT
    @JvmStatic fun supportsCovers(context: Context) = isModern(context)

    @VisibleForTesting
    @JvmSynthetic
    internal fun previewForTest(@Suppress("UNUSED_PARAMETER") context: Context, mode: Mode): Boolean {
        conceptPreview = mode.takeUnless { it == Mode.CLASSIC }
        return true
    }
}
