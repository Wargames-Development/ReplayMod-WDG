package com.replaymod.replay.camera;

import de.johni0702.minecraft.gui.utils.lwjgl.vector.Vector3f;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;

final class FlyCameraMovement {
    private FlyCameraMovement() {}

    static Vector3f direction(GameSettings keys, float yaw, float pitch) {
        // Front-facing F5 reverses the rendered view without changing the entity angles.
        int facing = keys.thirdPersonView == 2 ? -1 : 1;
        int forward = facing * axis(keys.keyBindForward, keys.keyBindBack);
        int left = facing * axis(keys.keyBindLeft, keys.keyBindRight);
        int up = axis(keys.keyBindJump, keys.keyBindSneak);
        if (forward == 0 && left == 0 && up == 0) return new Vector3f();

        // Minecraft yaw zero looks along +Z, with +X to the viewer's left.
        double heading = Math.toRadians(yaw);
        double tilt = Math.toRadians(pitch);
        double horizontal = forward * Math.cos(tilt);
        Vector3f direction = new Vector3f(
                (float) (left * Math.cos(heading) - horizontal * Math.sin(heading)),
                (float) (up - forward * Math.sin(tilt)),
                (float) (left * Math.sin(heading) + horizontal * Math.cos(heading)));
        if (direction.lengthSquared() < 1e-12f) return new Vector3f();
        return direction.normalise(direction);
    }

    private static int axis(KeyBinding positive, KeyBinding negative) {
        return (positive.getIsKeyPressed() ? 1 : 0) - (negative.getIsKeyPressed() ? 1 : 0);
    }
}
