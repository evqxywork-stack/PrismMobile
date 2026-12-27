package com.movtery.zalithlauncher.plugins.driver

/** A driver selection is a stable ID, not an arbitrary native-library path from an import. */
data class Driver(
    val driver: String, val path: String,
    val label: String = driver, val version: String? = null,
    val packageName: String? = null
)
