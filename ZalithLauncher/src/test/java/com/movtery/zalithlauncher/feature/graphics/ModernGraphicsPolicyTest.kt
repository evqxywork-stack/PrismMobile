package com.movtery.zalithlauncher.feature.graphics

import org.junit.Assert.*
import org.junit.Test

class ModernGraphicsPolicyTest {
    private fun plan(
        modern: Boolean = true, argument: Boolean = true, sdl: Boolean = true,
        native: Boolean = false, gl4es: Boolean = false, mobile: Boolean = false,
        options: String? = "default", vulkan: Boolean = true, vulkan12: Boolean = true,
        driver: String = "Turnip"
    ) = ModernGraphicsPolicy.plan(modern, argument, sdl, native, gl4es, mobile,
        options, vulkan, vulkan12, driver)

    @Test fun terrainFailureUsesZinkAndSystemDriver() {
        val p = plan(mobile = true)
        assertTrue(p.fallbackToZink)
        assertEquals("OPENGL", p.backend)
        assertTrue(p.preferSystemDriver)
    }

    @Test fun explicitVulkanSurvivesMobileGluesFallback() {
        val p = plan(mobile = true, options = "vulkan")
        assertTrue(p.fallbackToZink)
        assertEquals("VULKAN", p.backend)
        assertTrue(p.preferSystemDriver)
    }

    @Test fun nativeRendererSelectsVulkanUnlessInstanceSpecifiesOpenGL() {
        assertEquals("VULKAN", plan(native = true).backend)
        assertEquals("OPENGL", plan(native = true, options = "opengl").backend)
    }

    @Test fun nativeRendererUsesZinkWhenVulkan12IsAbsent() {
        assertEquals("OPENGL", plan(native = true, vulkan12 = false).backend)
    }

    @Test fun modernDefaultMayUseMinecraftDefaultApi() {
        assertNull(plan(gl4es = true).backend)
        assertEquals("OPENGL", plan(gl4es = true, vulkan12 = false).backend)
        assertEquals("OPENGL", plan(gl4es = true, sdl = false).backend)
    }

    @Test fun olderMinecraftAndCustomDriverAreUnchanged() {
        val old = plan(modern = false, mobile = true)
        assertNull(old.backend)
        assertFalse(old.fallbackToZink)
        assertFalse(old.preferSystemDriver)
        assertFalse(plan(mobile = true, driver = "Custom Turnip").preferSystemDriver)
        assertFalse(plan(mobile = true, driver = "Bundled Turnip (force)").preferSystemDriver)
        assertTrue(plan(driver = "System Vulkan").preferSystemDriver)
    }

    @Test fun noVulkanDeviceDoesNotPretendZinkWorks() {
        val p = plan(mobile = true, vulkan = false, vulkan12 = false)
        assertFalse(p.fallbackToZink)
        assertFalse(p.preferSystemDriver)
        assertNotNull(p.reason)
    }

    @Test fun versionWithoutGraphicsApiFlagNeverReceivesOne() {
        assertNull(plan(argument = false, native = true).backend)
    }
}
