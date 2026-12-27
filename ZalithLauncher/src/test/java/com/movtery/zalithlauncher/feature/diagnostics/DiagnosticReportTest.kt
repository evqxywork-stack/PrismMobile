package com.movtery.zalithlauncher.feature.diagnostics

import org.junit.Assert.*
import org.junit.Test

class DiagnosticReportTest {
    @Test fun terrainFailureRemainsUsefulWithoutAccountArguments() {
        val log = """
            Info: Device model: Example Phone
            Info: Renderer: MobileGlues 1.3.5
            JVMArg: --accessToken
            JVMArg: shader-secret-value-that-looks-technical
            JVMArg: --username
            JVMArg: private-player-name
            JVMArg: --graphicsBackend
            JVMArg: OPENGL
            JVMArg: -Dorg.lwjgl.opengl.libname=/data/app/abc/plugin/lib/arm64/libmobileglues.so
            Added custom env: DOTCRAFT_MODERN_BACKEND=sdl
            [12:51:49] [Render thread/INFO]: Using graphics backend OpenGL
            [12:51:51] [Render thread/INFO]: Info log when linking program containing VERTEX minecraft:core/terrain
            ERROR: 0:224: '_uniform' : undeclared identifier
            [12:52:02] [Server thread/INFO]: Starting integrated minecraft server version 26.3
            [12:52:10] [Server thread/INFO]: private-player-name logged in with entity id 11
            [12:52:12] [Render thread/INFO]: System chat: private-player-name shared an error
        """.trimIndent()
        val out = DiagnosticReport.selectTechnicalLines(log)
        assertTrue(out.contains("Example Phone"))
        assertTrue(out.contains("MobileGlues 1.3.5"))
        assertTrue(out.contains("Graphics API argument: OPENGL"))
        assertTrue(out.contains("minecraft:core/terrain"))
        assertTrue(out.contains("'_uniform' : undeclared identifier"))
        assertTrue(out.contains("Starting integrated minecraft server version 26.3"))
        assertFalse(out.contains("shader-secret-value"))
        assertFalse(out.contains("private-player-name"))
        assertFalse(out.contains("/data/app/abc/plugin"))
    }

    @Test fun removesKnownPrivatePatternsFromTechnicalLines() {
        val log = """
            ERROR: account accessToken=super-secret
            ERROR: x-api-key=private-api
            ERROR: request https://example.net/private?secret=1234
            ERROR: player example@example.net from 198.51.100.91
            ERROR: request id 04ef0056-927e-4e4a-980a-e6d5aa9a2c38
            ERROR: JWT eyJABCDEFGHIJKLM.abcdefghijklmnop.abcdefghijklmnop
            ERROR: GL initialization failed
        """.trimIndent()
        val out = DiagnosticReport.selectTechnicalLines(log)
        for (sensitive in listOf("super-secret","private-api","example.net/private","example@example.net","198.51.100.91","04ef0056","eyJABCDEFGHIJKLM")) assertFalse(out.contains(sensitive))
        assertTrue(out.contains("GL initialization failed"))
    }

    @Test fun reportIsBoundedToRecentTechnicalMessages() {
        val out = DiagnosticReport.selectTechnicalLines((0..2700).joinToString("\n") { "ERROR: shader index $it" })
        assertEquals(2200, out.lines().size)
        assertTrue(out.endsWith("shader index 2700"))
        assertTrue(out.startsWith("ERROR: shader index 501"))
    }
}
