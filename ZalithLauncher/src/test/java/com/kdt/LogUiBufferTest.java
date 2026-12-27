package com.kdt;

import org.junit.Test;
import static org.junit.Assert.*;

public class LogUiBufferTest {
    @Test public void burstPostsOneBatchAndPreservesOrder() {
        LogUiBuffer buffer = new LogUiBuffer(100);
        assertTrue(buffer.append("one"));
        assertFalse(buffer.append("two"));
        assertFalse(buffer.append("three"));
        assertEquals("one\ntwo\nthree\n", buffer.drain());
        assertTrue(buffer.append("four"));
        assertEquals("four\n", buffer.drain());
    }

    @Test public void queueAndVisibleHistoryKeepNewestText() {
        LogUiBuffer buffer = new LogUiBuffer(10);
        assertTrue(buffer.append("0123456789abcdef"));
        assertEquals("789abcdef\n", buffer.drain());
        assertEquals("5678901234", LogUiBuffer.boundedTail("1234567890","1234",10));
        assertEquals("6789012345", LogUiBuffer.boundedTail("old","123456789012345",10));
    }

    @Test public void clearCancelsBatchAndNextCaptureCanSchedule() {
        LogUiBuffer buffer = new LogUiBuffer(20);
        assertTrue(buffer.append("old"));
        buffer.clear();
        assertEquals("", buffer.drain());
        assertTrue(buffer.append("new"));
        assertEquals("new\n", buffer.drain());
    }
}
