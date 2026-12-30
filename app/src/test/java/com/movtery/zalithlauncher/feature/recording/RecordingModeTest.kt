package com.movtery.zalithlauncher.feature.recording

import org.junit.Assert.*
import org.junit.Test

class RecordingModeTest {
    @Test fun fullHdAt120WhenSupported() {
        val mode = RecordingMode.candidates(1920,1080,120,2,2) { true }.first()
        assertEquals(120, mode.fps)
        assertEquals(RecordingSize(1920,1080), mode.size)
    }
    @Test fun prioritizeRequested120WithSmallerRecordingOnly() {
        val mode = RecordingMode.candidates(1920,1080,120,2,2) {
            it.fps <= 60 || (it.fps <= 120 && it.size.width <= 1280 && it.size.height <= 720)
        }.first()
        assertEquals(120, mode.fps)
        assertTrue(mode.size.width <= 1280)
        assertTrue(mode.size.height <= 720)
    }
    @Test fun lowerFrameRateIfEvery120And90ModeIsUnsupported() {
        val mode = RecordingMode.candidates(1920,1080,120,2,2) { it.fps <= 60 }.first()
        assertEquals(60, mode.fps)
        assertEquals(RecordingSize(1920,1080), mode.size)
    }
    @Test fun neverExceedUserChoiceOrUnsupportedProfiles() {
        val list = RecordingMode.candidates(1920,1080,30,16,16) { it.fps == 24 || it.fps == 15 }
        assertTrue(list.isNotEmpty())
        assertEquals(24, list.first().fps)
        assertTrue(list.all { it.fps <= 30 && it.size.width % 16 == 0 && it.size.height % 16 == 0 })
        assertTrue(RecordingMode.candidates(1920,1080,120,2,2) { false }.isEmpty())
    }
    @Test fun exact120SlotClockDoesNotDriftOrCreateBacklog() {
        val origin = 2_000_000_000L
        val pacer = FramePacer(120, origin)
        repeat(120) {
            val due = pacer.nextDueNs
            assertTrue(due < origin + 1_000_000_000L)
            assertFalse(pacer.advance(due - 1))
            assertTrue(pacer.advance(due))
        }
        assertEquals(origin + 1_000_000_000L, pacer.nextDueNs)
        val late = origin + 3_000_000_000L
        assertTrue(pacer.advance(late))
        assertTrue(pacer.nextDueNs > late)
        assertTrue(pacer.nextDueNs - late <= 8_333_334L)
        assertFalse(pacer.advance(late))
    }
    @Test fun measuredRateUsesRealVideoTimelineNotRequestedFps() {
        assertEquals(120, RecordingMode.measuredFps(121,0,1_000_000))
        assertEquals(47, RecordingMode.measuredFps(95,0,2_000_000))
        assertEquals(0, RecordingMode.measuredFps(1,0,0))
    }
}
