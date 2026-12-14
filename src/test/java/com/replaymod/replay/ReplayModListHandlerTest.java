package com.replaymod.replay;

import org.junit.Test;

import static com.replaymod.replay.ReplayModListHandler.differsOnlyByBuild;
import static org.junit.Assert.*;

public class ReplayModListHandlerTest {
    @Test
    public void acceptsOnlyNumericBuildChangesOnTheSameRelease() {
        assertTrue(differsOnlyByBuild("2.0.0_X375", "2.0.0_X377"));
        assertTrue(differsOnlyByBuild("2.5.2-WDG_X100", "2.5.2-WDG_X99"));
        assertFalse(differsOnlyByBuild("2.0.0_X375", "2.0.1_X377"));
        assertFalse(differsOnlyByBuild("2.0.0_X375", "2.0.0_X375"));
        assertFalse(differsOnlyByBuild("2.0.0", "2.0.0_X377"));
        assertFalse(differsOnlyByBuild("2.0.0_X375", "2.0.0_X377-beta"));
        assertFalse(differsOnlyByBuild("2.0.0_X375", null));
    }
}
