package com.replaymod.studio;

import org.junit.Test;
import static org.junit.Assert.*;

public class StudioSaveProgressTest {
    @Test public void startsIndeterminateThenBoundsReportedProgress() {
        StudioSaveProgress bar = new StudioSaveProgress();
        assertTrue(Float.isNaN(bar.getProgress()));
        assertEquals(190, bar.getMinSize().getWidth());
        assertEquals(36, bar.getMinSize().getHeight());
        assertEquals(0, bar.setProgress(-1).getProgress(), 0);
        assertEquals(.25f, bar.setProgress(.25f).getProgress(), 0);
        assertEquals(1, bar.setProgress(1.5f).getProgress(), 0);
    }
}
