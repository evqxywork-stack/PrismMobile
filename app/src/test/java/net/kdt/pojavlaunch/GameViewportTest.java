package net.kdt.pojavlaunch;

import org.junit.Test;
import static org.junit.Assert.*;

public class GameViewportTest {
    @Test public void widePhonePreservesFullHdWithPillars() {
        GameViewport v = GameViewport.custom(2400, 1080, 1920, 1080, false);
        assertEquals(1920, v.renderWidth);
        assertEquals(1080, v.renderHeight);
        assertEquals(240, v.left);
        assertEquals(0, v.top);
        assertEquals(1920, v.width);
        assertEquals(1080, v.height);
        assertFalse(v.contains(239, 540));
        assertTrue(v.contains(240, 540));
        assertEquals(0, v.toRenderX(240), .01f);
        assertEquals(960, v.toRenderX(1200), .01f);
        assertEquals(1920, v.toRenderX(2200), .01f);
        assertEquals(1200, v.toDisplayX(960), .01f);
        assertEquals(540, v.toDisplayY(540), .01f);
    }

    @Test public void fourThreeTabletUsesLetterboxAndExactBuffer() {
        GameViewport v = GameViewport.custom(1600, 1200, 1920, 1080, false);
        assertEquals(0, v.left);
        assertEquals(150, v.top);
        assertEquals(1600, v.width);
        assertEquals(900, v.height);
        assertEquals(1920, v.renderWidth);
        assertEquals(1080, v.renderHeight);
        assertEquals(540, v.toRenderY(600), .01f);
        assertEquals(150, v.toDisplayY(0), .01f);
        assertEquals(1050, v.toDisplayY(1080), .01f);
        assertFalse(v.contains(800, 1200));
    }

    @Test public void stretchChangesPresentationNotRenderResolution() {
        GameViewport v = GameViewport.custom(2400, 1080, 1920, 1080, true);
        assertEquals(0, v.left);
        assertEquals(0, v.top);
        assertEquals(2400, v.width);
        assertEquals(1080, v.height);
        assertEquals(1920, v.renderWidth);
        assertEquals(1080, v.renderHeight);
        assertEquals(.8f, v.scaleX(), .001f);
        assertEquals(1f, v.scaleY(), .001f);
        assertEquals(960, v.toRenderX(1200), .01f);
        assertEquals(540, v.toRenderY(540), .01f);
        assertEquals(1200, v.toDisplayX(v.toRenderX(1200)), .01f);
        assertEquals(0, v.toRenderX(-100), .01f);
    }

    @Test public void oddValuesRemainExactAndInvalidSizesRejected() {
        GameViewport v = GameViewport.custom(2199, 1079, 1919, 1079, false);
        assertEquals(1919, v.renderWidth);
        assertEquals(1079, v.renderHeight);
        assertTrue(GameViewport.validResolution(3840, 2160));
        assertFalse(GameViewport.validResolution(0, 0));
        assertFalse(GameViewport.validResolution(4096, 4096));
        assertFalse(GameViewport.validResolution(99999999, Integer.MAX_VALUE));
    }
    @Test public void adaptiveBufferPreservesOriginalPillarsStretchAndInputCoordinates() {
        GameViewport base = GameViewport.custom(2400,1080,1920,1080,false);
        GameViewport low = base.withRenderScale(75);
        assertEquals(1440, low.renderWidth);
        assertEquals(810, low.renderHeight);
        assertEquals(base.left,low.left);
        assertEquals(base.width,low.width);
        assertEquals(base.height,low.height);
        assertEquals(720,low.toRenderX(1200),.01f);
        assertEquals(405,low.toRenderY(540),.01f);
        assertEquals(1200,low.toDisplayX(720),.01f);
        assertFalse(low.contains(239,540));
        GameViewport stretch = GameViewport.custom(2400,1080,1920,1080,true).withRenderScale(50);
        assertEquals(960,stretch.renderWidth);
        assertEquals(540,stretch.renderHeight);
        assertEquals(2400,stretch.width);
        assertEquals(1080,stretch.height);
        assertEquals(480,stretch.toRenderX(1200),.01f);
        assertEquals(270,stretch.toRenderY(540),.01f);
        assertSame(base,base.withRenderScale(100));
        GameViewport narrow = GameViewport.custom(1800,900,240,900,false);
        // Cannot safely halve a buffer whose short side is already at the GUI floor.
        assertSame(narrow,narrow.withRenderScale(50));
    }
}
