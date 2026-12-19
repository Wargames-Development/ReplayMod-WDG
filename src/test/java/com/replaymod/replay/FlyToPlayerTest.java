package com.replaymod.replay;

import com.replaymod.replaystudio.util.Location;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class FlyToPlayerTest {
    @Test public void cameraLooksAtEyeLevelFromBehindForAnyHeading() {
        for (float yaw : new float[]{0, 90, -90, 180, 315, 725}) {
            Location position = ReplayHandler.flyToPosition(-45, 82.5, 12, yaw);
            double angle = Math.toRadians(position.getYaw());
            assertEquals(yaw, position.getYaw(), 0);
            assertEquals(-45, position.getX() - 3 * Math.sin(angle), 1e-6);
            assertEquals(12, position.getZ() + 3 * Math.cos(angle), 1e-6);
            assertEquals(83.5, position.getY(), 1e-6);
            assertEquals(82.5, position.getY() - 3 * Math.tan(Math.toRadians(position.getPitch())), 1e-6);
        }
    }
}
