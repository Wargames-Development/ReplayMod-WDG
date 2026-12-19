package com.replaymod.replay.camera;

import de.johni0702.minecraft.gui.utils.lwjgl.vector.Vector3f;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import org.junit.Test;
import org.lwjgl.input.Keyboard;

import static org.junit.Assert.assertEquals;

public class FlyCameraMovementTest {
    private final GameSettings settings = new GameSettings();

    @Test public void wasdFollowsTheVisibleHeadingInEveryPerspective() {
        for (int view = 0; view <= 2; view++) {
            settings.thirdPersonView = view;
            int sign = view == 2 ? -1 : 1;
            check(0, 0, 0, 0, sign, Keyboard.KEY_W);
            check(0, 0, 0, 0, -sign, Keyboard.KEY_S);
            check(0, 0, sign, 0, 0, Keyboard.KEY_A);
            check(0, 0, -sign, 0, 0, Keyboard.KEY_D);
            check(90, 0, -sign, 0, 0, Keyboard.KEY_W);
            check(90, 0, 0, 0, -sign, Keyboard.KEY_D);
            check(180, 0, 0, 0, -sign, Keyboard.KEY_W);
            check(-90, 0, sign, 0, 0, Keyboard.KEY_W);
            check(0, -30, 0, sign * 0.5, sign * Math.sqrt(0.75), Keyboard.KEY_W);
            check(0, -30, 0, 1, 0, Keyboard.KEY_SPACE);
            check(0, -30, 0, -1, 0, Keyboard.KEY_LSHIFT);
        }
    }

    @Test public void simultaneousKeysCombineOnceAndOppositesCancel() {
        check(45, 0, 0, 0, 1, Keyboard.KEY_W, Keyboard.KEY_A);
        check(0, 0, 0, 0, 0, Keyboard.KEY_W, Keyboard.KEY_S);
        check(0, 0, 0, 0, 0, Keyboard.KEY_A, Keyboard.KEY_D);
        check(0, 90, 0, 0, 0, Keyboard.KEY_W, Keyboard.KEY_SPACE);
    }

    private void check(float yaw, float pitch, double x, double y, double z, int... keys) {
        for (int key : keys) KeyBinding.setKeyBindState(key, true);
        try {
            Vector3f direction = FlyCameraMovement.direction(settings, yaw, pitch);
            assertEquals(x, direction.x, 1e-6);
            assertEquals(y, direction.y, 1e-6);
            assertEquals(z, direction.z, 1e-6);
        } finally {
            for (int key : keys) KeyBinding.setKeyBindState(key, false);
        }
    }
}
