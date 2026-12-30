package com.movtery.zalithlauncher.feature.recording

import org.junit.Assert.*
import org.junit.Test

class RecordingSizeTest {
    @Test fun exactCommonResolution() {
        assertEquals(RecordingSize(1920, 1080), RecordingSize.fromRender(1920, 1080))
        assertEquals(RecordingSize(1280, 720), RecordingSize.fromRender(1280, 720))
    }

    @Test fun largeRenderTargetIsBoundedAndPreservesAspect() {
        val size = RecordingSize.fromRender(7680, 4320)
        assertEquals(RecordingSize(1920, 1080), size)
        val ultrawide = RecordingSize.fromRender(2400, 1080)
        assertTrue(ultrawide.width <= 1920)
        assertTrue(ultrawide.width.toLong() * ultrawide.height <= RecordingSize.MAX_PIXELS)
        assertEquals(2400.0 / 1080, ultrawide.width.toDouble() / ultrawide.height, 0.01)
    }

    @Test fun supportsCodecAlignmentAndReducedPixelBudget() {
        val size = RecordingSize.fromRender(1920, 1080, 16, 16, 1280L * 720L)
        assertEquals(0, size.width % 16)
        assertEquals(0, size.height % 16)
        assertTrue(size.width.toLong() * size.height <= 1280L * 720L)
    }

    @Test(expected = IllegalArgumentException::class) fun invalidTargetIsRejected() {
        RecordingSize.fromRender(0, 720)
    }
}
