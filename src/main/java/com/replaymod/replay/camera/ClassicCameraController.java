package com.replaymod.replay.camera;

import de.johni0702.minecraft.gui.utils.lwjgl.vector.Vector3f;
import net.minecraft.client.Minecraft;

public class ClassicCameraController implements CameraController {
    private static final double SPEED_CHANGE = 0.5;
    private static final double LOWER_SPEED = 2;
    private static final double UPPER_SPEED = 20;

    private final CameraEntity camera;

    private double MAX_SPEED = 10;
    private double THRESHOLD = MAX_SPEED / 20;
    private double DECAY = MAX_SPEED/3;

    private Vector3f direction;
    private double motion;
    private long lastCall = System.currentTimeMillis();

    public ClassicCameraController(CameraEntity camera) {
        this.camera = camera;
    }

    @Override
    public void update(float partialTicksPassed) {
        Vector3f input = FlyCameraMovement.direction(Minecraft.getMinecraft().gameSettings,
                camera.rotationYaw, camera.rotationPitch);
        boolean moving = input.lengthSquared() > 0;
        // Coast on release, but change direction immediately when a new key is pressed.
        if (moving) direction = input;
        updateMovement(moving);
    }

    @Override
    public void increaseSpeed() {
        setCameraMaximumSpeed(MAX_SPEED + SPEED_CHANGE);
    }

    @Override
    public void decreaseSpeed() {
        setCameraMaximumSpeed(MAX_SPEED - SPEED_CHANGE);
    }

    private void setCameraMaximumSpeed(double maxSpeed) {
        if(maxSpeed < LOWER_SPEED || maxSpeed > UPPER_SPEED) return;
        MAX_SPEED = maxSpeed;
        THRESHOLD = MAX_SPEED / 20;
        DECAY = 5;
    }

    private void updateMovement(boolean speedup) {
        long frac = System.currentTimeMillis() - lastCall;

        if(frac == 0) return;

        double decFac = Math.max(0, 1 - (DECAY * (frac / 1000D)));

        if(speedup) {
            if(motion < THRESHOLD) motion = THRESHOLD;
            motion /= decFac;
        } else {
            motion *= decFac;
        }

        motion = Math.min(motion, MAX_SPEED);

        lastCall = System.currentTimeMillis();

        if(direction == null || direction.lengthSquared() == 0 || motion < THRESHOLD) {
            return;
        }

        double factor = motion * (frac / 1000D) * (com.replaymod.core.utils.Utils.isCtrlDown() ? 8 : 1);

        camera.moveCamera(direction.x * factor, direction.y * factor, direction.z * factor);
    }
}
