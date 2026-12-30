package com.movtery.zalithlauncher.feature.update

import org.junit.Assert.*
import org.junit.Test

class UpdateCheckCadenceTest {
    @Test fun failedReadRetriesAfterFiveMinutesRatherThanTwelveHours() {
        val start=1_000_000L
        assertTrue(UpdateCheckCadence.due(start,0,0))
        assertFalse(UpdateCheckCadence.due(start+299_999,0,start))
        assertTrue(UpdateCheckCadence.due(start+300_000,0,start))
    }
    @Test fun latestResultAndClockChangesDetermineRetry() {
        val start=1_000_000L
        assertFalse(UpdateCheckCadence.due(start+300_000,start,0))
        assertTrue(UpdateCheckCadence.due(start+UpdateCheckCadence.NORMAL_MS,start,0))
        assertFalse(UpdateCheckCadence.due(start+500,start,start+400))
        assertTrue(UpdateCheckCadence.due(start+300_400,start,start+400))
        assertTrue(UpdateCheckCadence.due(start-1,start,0))
    }
}
